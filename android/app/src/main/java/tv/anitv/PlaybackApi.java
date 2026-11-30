package tv.anitv;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import okhttp3.HttpUrl;

final class PlaybackApi implements AutoCloseable {
    interface Result<T> { void success(T value); void error(String message); default void progress(String message) {} default void partial(T value) {} }
    interface Parser<T> { T parse(byte[] bytes) throws IOException; }
    static final class Task {
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private volatile CatalogRepository.Job job;
        private final java.util.Set<CatalogRepository.Job> jobs=java.util.concurrent.ConcurrentHashMap.newKeySet();
        void cancel() { cancelled.set(true); if (job != null) job.cancel();for(CatalogRepository.Job item:jobs)item.cancel();jobs.clear(); }
    }
    private final CatalogRepository repository;
    private final HttpUrl base;
    private final AccountSession session;
    private final android.content.SharedPreferences episodePrefs;
    private final java.util.Map<Long, String> preferredTitles = new java.util.HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean closed;
    PlaybackApi(Context context) {
        AniApp app = (AniApp) context.getApplicationContext();
        episodePrefs=app.getSharedPreferences("episode-cache",Context.MODE_PRIVATE);
        repository = new CatalogRepository(app.http().newBuilder().readTimeout(50, java.util.concurrent.TimeUnit.SECONDS)
                .callTimeout(60, java.util.concurrent.TimeUnit.SECONDS).build(), new File(context.getCacheDir(), "episode-metadata"));
        base = HttpUrl.get(new Library(context).endpoint());
        session = new AccountSession(context);
    }
    static HttpUrl episodesUrl(HttpUrl base, long id, String title) {
        if (current(base)) return base.newBuilder().addPathSegment("vod").addPathSegment("episode")
                .addQueryParameter("title", title).build();
        return base.newBuilder().addPathSegment("bangumi").addPathSegment("episodes").addPathSegment(Long.toString(id)).build();
    }
    static HttpUrl sourcesUrl(HttpUrl base, long id, String title, Episode episode) {
        if (current(base)) return base.newBuilder().addPathSegment("vod").addPathSegment("get")
                .addQueryParameter("title", title).addQueryParameter("episode", episode.named ? episode.title : "第" + episode.number + "集").build();
        return base.newBuilder().addPathSegment("vod").addPathSegment(Long.toString(id)).addPathSegment(Integer.toString(episode.number)).build();
    }
    private static boolean current(HttpUrl base) { return base.host().equals(HttpUrl.get(Library.DEFAULT_ENDPOINT).host()); }
    static HttpUrl canonicalEpisodesUrl(HttpUrl base, long id) {
        return base.newBuilder().addPathSegment("bangumi").addPathSegment("episodes").addPathSegment(Long.toString(id)).build();
    }
    Task episodes(long id, String title, Result<List<Episode>> result) {
        return episodes(id, new String[]{title}, result);
    }
    Task episodes(long id, String[] titles, Result<List<Episode>> result) {
        return episodes(id, titles, new java.util.HashSet<>(), result);
    }
    boolean episodesById(long id) {
        return !current(base) || session.snapshot(base).available && id > 0 && id < Show.BANGUMI_OFFSET;
    }
    Task episodes(long id, String[] titles, java.util.Set<String> attempted, Result<List<Episode>> result) {
        AccountSession.Snapshot account = session.snapshot(base);
        boolean byId = !current(base) || account.available && id > 0 && id < Show.BANGUMI_OFFSET;
        if (byId) {
            HttpUrl url = canonicalEpisodesUrl(base, id);
            if (!attempted.add(url.toString())) return null;
            return fetchSingleEpisodes(url, account, new Task(), result);
        }
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
        String preferred = preferredTitles.get(id);
        if (preferred != null) names.add(preferred);
        java.util.Collections.addAll(names, MetadataTitles.queries(titles));
        if (names.isEmpty()) names.add("");
        names.removeAll(attempted);
        if (names.isEmpty()) return null;
        Task task = new Task();
        attemptGuestEpisodes(id, names.iterator(), attempted, null, account, task, result);
        return task;
    }
    static boolean titleMiss(String message) {
        // AniCh also returns this specific HTTP 500 for an unmatched title.
        return message != null && (message.startsWith("HTTP 404：")
                || message.equals("HTTP 500：Assignment to constant variable."));
    }
    private void attemptGuestEpisodes(long id, java.util.Iterator<String> names, java.util.Set<String> attempted,
            String firstError, AccountSession.Snapshot account, Task task, Result<List<Episode>> result) {
        if (closed || task.cancelled.get()) return;
        String candidate = names.next();
        attempted.add(candidate);
        fetchSingleEpisodes(episodesUrl(base, id, candidate), account, task, new Result<List<Episode>>() {
            @Override public void success(List<Episode> values) {
                if (!values.isEmpty()) {
                    if (id > 0) preferredTitles.put(id, candidate);
                    result.success(values);
                } else if (names.hasNext()) {
                    attemptGuestEpisodes(id, names, attempted, firstError, account, task, result);
                } else if (firstError != null) {
                    result.error(firstError);
                } else {
                    result.success(values);
                }
            }
            @Override public void error(String message) {
                if (titleMiss(message) && names.hasNext()) {
                    attemptGuestEpisodes(id, names, attempted, message, account, task, result);
                } else {
                    result.error(message);
                }
            }
        });
    }
    private Task fetchSingleEpisodes(HttpUrl url, AccountSession.Snapshot account, Task task, Result<List<Episode>> result) {
        long cacheEpoch=EpisodeCache.epoch();
        long diskRevision=episodePrefs.getLong("revision",0);
        String key=url+"|"+account.revision+"|"+account.available+"|"+cacheEpoch;
        List<Episode> cached=EpisodeCache.get(key);
        if(cached!=null){main.post(()->{if(!closed && !task.cancelled.get())result.success(cached);});return task;}
        okhttp3.Request request=new okhttp3.Request.Builder().url(url).tag(CatalogRepository.CacheScope.class,
                new CatalogRepository.CacheScope(account.revision+":"+account.available+":"+diskRevision)).build();
        class EpisodesResult implements CatalogRepository.Listener {
            long cachedUntil;
            boolean active(){return !closed && !task.cancelled.get();}
            public void loadedCache(byte[] bytes,long remaining){cachedUntil=android.os.SystemClock.elapsedRealtime()+remaining;loaded(bytes,true);}
            public void loaded(byte[] bytes,boolean stored){
                if(!active())return;
                repository.decode(()->{
                    try{
                        List<Episode> values=PlaybackCodec.episodes(bytes);
                        if(stored && values.isEmpty())throw new IOException("本地剧集为空");
                        main.post(()->{
                            if(!active())return;
                            EpisodeCache.put(key,values,cacheEpoch,stored?cachedUntil-android.os.SystemClock.elapsedRealtime():EpisodeCache.TTL_MS);
                            if(!stored && EpisodeCache.epoch()==cacheEpoch)repository.save(request,bytes);
                            result.success(values);
                        });
                    }catch(IOException error){main.post(()->{
                        if(!active())return;
                        if(stored)task.job=repository.request(request,false,this);
                        else result.error(AccountSession.userFacingError(WirePayload.readError(error)));
                    });}
                });
            }
            public void failed(String error){if(active())result.error(AccountSession.userFacingError(error));}
        }
        // Fresh disk metadata is authoritative for its remaining TTL, as is the memory cache.
        task.job=repository.request(request,true,false,new EpisodesResult());
        if(task.cancelled.get())task.job.cancel();return task;
    }

    Task sources(long id, String[] titles, Episode episode, Result<List<PlaySource>> result) {
        java.util.LinkedHashSet<String> candidates = new java.util.LinkedHashSet<>();
        if (preferredTitles.containsKey(id)) candidates.add(preferredTitles.get(id));
        String[] queryTitles = titles == null ? new String[0] : titles;
        java.util.Collections.addAll(candidates, current(base) ? MetadataTitles.queries(queryTitles)
                : new String[]{queryTitles.length > 0 ? queryTitles[0] : ""});
        Task task = new Task();
        java.util.List<String> names=new java.util.ArrayList<>(candidates);
        AccountSession.Snapshot account = session.snapshot(base);
        if(current(base) && account.available && id>0 && id<Show.BANGUMI_OFFSET) {
            result.progress("正在读取完整线路…");
            HttpUrl full=base.newBuilder().addPathSegment("vod").addPathSegment(Long.toString(id)).addPathSegment(Integer.toString(episode.number)).build();
            request(full,PlaybackCodec::sources,task,new Result<List<PlaySource>>() {
                public void success(List<PlaySource> values){result.success(values);}
                public void error(String message){
                    result.error(AccountSession.requiresLogin(message) ? AccountSession.LOGIN_REQUIRED : "完整取源失败："+message);
                }
            });
        } else new SourceCollector(id,names,episode,task,result).pump();
        return task;
    }
    /** Two requests at a time; merge in metadata order, independent of response timing. */
    private final class SourceCollector {
        final long id;final java.util.List<String> titles;final Episode episode;final Task task;final Result<List<PlaySource>> result;
        final java.util.Map<Integer,List<PlaySource>> batches=new java.util.HashMap<>();
        int next,active,completed;String error;
        SourceCollector(long id,java.util.List<String> titles,Episode episode,Task task,Result<List<PlaySource>> result){this.id=id;this.titles=titles;this.episode=episode;this.task=task;this.result=result;}
        void pump(){
            if(closed || task.cancelled.get())return;
            if(completed==titles.size()){
                SourceMerge merged=new SourceMerge();
                for(int i=0;i<titles.size();i++){List<PlaySource> batch=batches.get(i);if(batch!=null){merged.addAll(batch);if(!batch.isEmpty()&&!preferredTitles.containsKey(id))preferredTitles.put(id,titles.get(i));}}
                List<PlaySource> values=merged.snapshot();if(!values.isEmpty()||error==null)result.success(values);else result.error(error);return;
            }
            while(active<2 && next<titles.size()){
                final int index=next++;active++;
                result.progress("正在收集线路 "+completed+"/"+titles.size());
                request(sourcesUrl(base,id,titles.get(index),episode),PlaybackCodec::sources,task,new Result<List<PlaySource>>(){
                    public void success(List<PlaySource> values){
                        batches.put(index,values);
                        if (!values.isEmpty() && completed + 1 < titles.size()) result.partial(values);
                        done();
                    }
                    public void error(String message){
                        if (!AccountSession.requiresLogin(error) || AccountSession.requiresLogin(message)) error = message;
                        done();
                    }
                    private void done(){active--;completed++;pump();}
                });
            }
        }
    }
    private <T> Task request(HttpUrl url, Parser<T> parser, Result<T> result) {
        return request(url, parser, new Task(), result);
    }
    private <T> Task request(HttpUrl url, Parser<T> parser, Task task, Result<T> result) {
        if (closed || task.cancelled.get()) return task;
        final CatalogRepository.Job[] pending={null};
        task.job = repository.get(url, false, new CatalogRepository.Listener() {
            @Override public void loaded(byte[] bytes, boolean cached) {
                task.jobs.remove(pending[0]);
                if (closed || task.cancelled.get()) return;
                repository.decode(() -> {
                    try {
                        T value = parser.parse(bytes);
                        main.post(() -> { if (!closed && !task.cancelled.get()) result.success(value); });
                    } catch (IOException e) { main.post(() -> { if (!closed && !task.cancelled.get()) result.error(AccountSession.userFacingError(WirePayload.readError(e))); }); }
                });
            }
            @Override public void failed(String message) { task.jobs.remove(pending[0]);if (!closed && !task.cancelled.get()) result.error(AccountSession.userFacingError(message)); }
        });
        pending[0]=task.job;task.jobs.add(task.job);
        if (task.cancelled.get()) task.job.cancel();
        return task;
    }
    @Override public void close() { closed = true; repository.close(); main.removeCallbacksAndMessages(null); }
}
