package tv.anitv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.bumptech.glide.Glide;
import java.io.File;
import okhttp3.HttpUrl;
import org.json.JSONObject;

public final class DetailActivity extends Activity {
    private CatalogRepository repository;
    private CatalogRepository.Job job, relatedJob;
    private int relatedRevision, relatedPosition, pendingRelated=-1;
    private LinearLayout relatedBlock;
    private RecyclerView relatedGrid;
    private PosterAdapter relatedAdapter;
    private java.util.List<Show> relatedCandidates=new java.util.ArrayList<>();
    private ScrollView pageScroll;
    private TextView favorite;
    private boolean destroyed;
    private boolean detailFresh, relatedFresh;
    private String detailFailure;
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView title, subtitle, overview, status;
    private ImageView poster;
    private PlaybackApi playback;
    private PlaybackApi.Task episodeTask;
    private java.util.List<Episode> episodes = new java.util.ArrayList<>();
    private TextView play, episodeStatus;
    private Show show;
    private String[] playbackTitles;
    private boolean selecting;
    private boolean resumed;
    private AlertDialog episodeDialog;
    private boolean restoreDetailPosition;
    private boolean favoritedInSession;
    private int hydratedFavoriteFields;
    private int contentGeneration;
    private boolean leavingForRelated,contentReleased;private int savedDetailScroll,savedRelatedPosition,savedHydratedFavoriteFields;private boolean savedRelatedFocus,savedFavoritedInSession;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(state!=null){restoreDetailPosition=true;savedDetailScroll=state.getInt("detail-scroll");savedRelatedPosition=state.getInt("detail-related");savedRelatedFocus=state.getBoolean("detail-related-focus");savedFavoritedInSession=state.getBoolean("detail-favorited-session");savedHydratedFavoriteFields=state.getInt("detail-hydrated-favorite-fields");}
        renderContent();
    }
    private void renderContent(){
        contentGeneration++;contentReleased=false;leavingForRelated=false;favoritedInSession=savedFavoritedInSession;hydratedFavoriteFields=savedHydratedFavoriteFields;detailFresh=false;relatedFresh=false;detailFailure=null;selecting=false;episodesLoading=false;episodesLoaded=false;episodeTitleMiss=false;pendingRelated=-1;relatedPosition=savedRelatedPosition;
        Ui.fullscreen(this);
        show = new Show(getIntent().getLongExtra("id", 0), value("title"), value("image"), PlaybackHistory.cleanSubtitle(value("subtitle")),getIntent().getBooleanExtra("r18",false));
        String[] savedTitles = getIntent().getStringArrayExtra("playbackTitles");
        playbackTitles = PlaybackHistory.names(show.id, show.title, new String[0],
                savedTitles == null ? new String[0] : savedTitles);
        relatedCandidates=new java.util.ArrayList<>();
        boolean demo = getIntent().getBooleanExtra("demo", false);
        Library library = new Library(this);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(Ui.gradient(0xff2a222b,Ui.BG)); root.setPadding(dp(32), dp(22), dp(32), dp(22));
        Ui.fitFullscreenContent(root, false);
        setContentView(root);
        TextView back = Ui.button(this, "‹  返回列表", v -> onBackPressed());
        root.addView(back, new LinearLayout.LayoutParams(-2,-2));
        pageScroll=new ScrollView(this);pageScroll.setFillViewport(true);
        LinearLayout.LayoutParams pageParams=new LinearLayout.LayoutParams(-1,0,1);pageParams.topMargin=dp(20);root.addView(pageScroll,pageParams);
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);pageScroll.addView(page,new ScrollView.LayoutParams(-1,-2));
        LinearLayout content = new LinearLayout(this);page.addView(content,new LinearLayout.LayoutParams(-1,-2));
        poster = new ImageView(this); poster.setScaleType(ImageView.ScaleType.CENTER_CROP);Ui.round(poster,8);
        content.addView(poster, new LinearLayout.LayoutParams(dp(175), dp(248)));
        Glide.with(this).load(show.image.isEmpty() ? null : show.image).override(dp(175), dp(248))
                .centerCrop().dontAnimate().placeholder(new PosterDrawable(show.id)).error(new PosterDrawable(show.id)).into(poster);
        LinearLayout right = new LinearLayout(this); right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -2, 1); rp.leftMargin = dp(28); content.addView(right, rp);
        title = Ui.text(this, show.title, 26, Ui.TEXT); Ui.bold(title); title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END); right.addView(title);
        subtitle = Ui.text(this, show.subtitle, 12, Ui.MUTED);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2); sp.topMargin = dp(12); right.addView(subtitle, sp);
        LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-1, -2); ap.topMargin = dp(22); right.addView(actions, ap);
        play = Ui.button(this, demo ? "界面示例" : "选集播放", v -> chooseEpisode());
        play.setBackground(Ui.emphasis(this,8));play.setSelected(true);
        play.setEnabled(!demo); play.setFocusable(!demo); play.setAlpha(demo ? .45f : 1);
        actions.addView(play);
        favorite = Ui.button(this, library.contains(show.id) ? "已收藏 · 移除" : "收藏番剧", null);
        favorite.setOnClickListener(v -> {
            boolean added = library.toggle(show);
            favoritedInSession = added;
            if (!added) hydratedFavoriteFields = 0;
            favorite.setText(added ? "已收藏 · 移除" : "收藏番剧");
        });
        LinearLayout.LayoutParams favParams = new LinearLayout.LayoutParams(-2, -2); favParams.leftMargin = dp(12);
        actions.addView(favorite, favParams); if (demo) favorite.requestFocus(); else play.requestFocus();
        episodeStatus = Ui.text(this, demo ? "界面示例 · 此卡片没有在线播放内容" : "正在读取剧集…", 11, Ui.ACCENT);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2); np.topMargin = dp(15); right.addView(episodeStatus, np);
        overview = Ui.text(this, demo ? "本地界面示例，没有在线播放内容。" : "正在读取番剧简介…", 14, Ui.MUTED);
        overview.setLineSpacing(dp(6), 1);overview.setMaxLines(4);overview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams overviewParams=new LinearLayout.LayoutParams(-1,-2);overviewParams.topMargin=dp(20);right.addView(overview,overviewParams);
        relatedBlock=new LinearLayout(this);relatedBlock.setOrientation(LinearLayout.VERTICAL);relatedBlock.setVisibility(View.GONE);
        LinearLayout.LayoutParams relatedParams=new LinearLayout.LayoutParams(-1,-2);relatedParams.topMargin=dp(24);page.addView(relatedBlock,relatedParams);
        TextView relatedTitle=Ui.text(this,"相关系列",18,Ui.TEXT);Ui.bold(relatedTitle);relatedBlock.addView(relatedTitle);
        relatedGrid=new RecyclerView(this);relatedGrid.setTag("related-series");relatedGrid.setContentDescription("相关季与剧场版");
        LinearLayoutManager relatedLayout=new LinearLayoutManager(this,RecyclerView.HORIZONTAL,false);relatedLayout.setInitialPrefetchItemCount(3);relatedGrid.setLayoutManager(relatedLayout);
        relatedGrid.setItemAnimator(null);relatedGrid.setHasFixedSize(true);relatedGrid.setItemViewCacheSize(4);relatedGrid.setClipToPadding(false);relatedGrid.setClipChildren(false);relatedGrid.setPadding(0,dp(8),0,dp(8));
        relatedAdapter=new PosterAdapter(this,new PosterAdapter.Events(){
            public void clicked(Show value){leavingForRelated=true;startActivity(new Intent(DetailActivity.this,DetailActivity.class).putExtra("id",value.id).putExtra("title",value.title).putExtra("image",value.image).putExtra("subtitle",value.subtitle).putExtra("r18",value.r18));}
            public void focused(int position){relatedPosition=position;pendingRelated=-1;pageScroll.smoothScrollTo(0,relatedBlock.getTop());}
        });relatedAdapter.horizontal();relatedAdapter.size(dp(120));relatedGrid.setAdapter(relatedAdapter);
        relatedBlock.addView(relatedGrid,new LinearLayout.LayoutParams(-1,PosterAdapter.cardHeight(this,dp(120))+dp(28)));
        relatedGrid.addOnScrollListener(new RecyclerView.OnScrollListener(){
            @Override public void onScrollStateChanged(RecyclerView view,int state){relatedAdapter.pauseImages(state!=RecyclerView.SCROLL_STATE_IDLE);}
        });
        status = Ui.text(this, "", 12, Ui.MUTED);status.setVisibility(View.GONE);root.addView(status);
        status.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){status.setVisibility(s.length()==0?View.GONE:View.VISIBLE);}public void afterTextChanged(android.text.Editable e){}});
        if (!demo && show.id > 0) {
            playback = new PlaybackApi(this); loadEpisodes();
            repository = new CatalogRepository(((AniApp) getApplication()).http(), new File(getCacheDir(), "details"));
            if (!show.fromBangumi()) loadRelated(library.endpoint());
            loadDetail(library, true);
        }
    }
    private void loadDetail(Library library, boolean allowCache) {
        final HttpUrl endpointUrl = HttpUrl.get(library.endpoint());
        HttpUrl url = show.fromBangumi() ? PublicCatalog.detail(show.metadataId()) : endpointUrl.newBuilder().addPathSegment("bangumi").addPathSegment("detail")
                .addPathSegment(Long.toString(show.id)).build();
        AccountSession account = new AccountSession(this);
        final String detailScope = show.fromBangumi() ? "" : account.cacheScope(endpointUrl);
        final okhttp3.Request detailRequest = show.fromBangumi() ? new okhttp3.Request.Builder().url(url).build() : account.scopedRequest(url, endpointUrl);
        final int contentToken=contentGeneration;
        final long historyRevision=new PlaybackHistory(this).revision();
        final Show initialShow=show;
        final String[] initialTitles=playbackTitles;
        job = repository.request(detailRequest, allowCache, new CatalogRepository.Listener() {
            @Override public void loaded(byte[] bytes, boolean cached) {
                repository.decode(() -> {
                    try {
                        JSONObject json = WirePayload.object(bytes);
                        String apiError = WirePayload.error(json, "详情接口返回错误");
                        for (int depth = 0; apiError == null && depth < 2; depth++) {
                            JSONObject data = json.optJSONObject("data");
                            if (data == null || (depth > 0 && json.has("id"))) break;
                            apiError = WirePayload.error(data, "详情接口返回错误");
                            json = data;
                        }
                        if (apiError != null) {
                            final String failure = apiError;
                            if (!cached) main.post(() -> failed(failure));
                            return;
                        }
                        PlaybackHistory.Entry metadata=HistoryMetadata.decode(json,new PlaybackHistory.Entry(initialShow,library.endpoint(),initialTitles));
                        String summary = WirePayload.text(json.opt(initialShow.fromBangumi() ? "summary" : "overview"), "暂无简介");
                        main.post(() -> {
                            if (destroyed || contentToken!=contentGeneration || cached && detailFresh) return;
                            if(!cached){detailFailure=null;detailFresh=true;if(initialShow.fromBangumi() || detailScope.equals(new AccountSession(DetailActivity.this).cacheScope(endpointUrl)))repository.save(detailRequest,bytes);}
                            String previousTitle=show.title;
                            String nextSubtitle=initialShow.subtitle.isEmpty()
                                    ? (metadata.show.subtitle.isEmpty()?show.subtitle:metadata.show.subtitle)
                                    : initialShow.subtitle;
                            show=new Show(show.id,metadata.show.title,metadata.show.image.isEmpty()?show.image:metadata.show.image,nextSubtitle,show.r18 || metadata.show.r18);
                            title.setText(show.title);
                            subtitle.setText(show.subtitle);
                            Glide.with(DetailActivity.this).load(show.image.isEmpty()?null:show.image).override(dp(175),dp(248))
                                    .centerCrop().dontAnimate().placeholder(new PosterDrawable(show.id)).error(new PosterDrawable(show.id)).into(poster);
                            String[] names = PlaybackHistory.names(show.id, show.title, metadata.titles, playbackTitles);
                            playbackTitles = names;
                            displayRelated();
                            new PlaybackHistory(DetailActivity.this).enrich(metadata,historyRevision);
                            hydratedFavoriteFields |= library.syncFavoriteFields(
                                    endpointUrl.toString(), show, favoritedInSession ? Library.REPLACE_ALL : hydratedFavoriteFields,
                                    MetadataTitles.merge(new String[]{initialShow.title, previousTitle}, names)) & Library.REPLACE_ALL;
                            if (!episodesLoading && episodeTitleMiss) loadEpisodes(true);
                            overview.setText(summary.isEmpty() ? "暂无简介" : summary);restoreDetailScroll();
                            status.setText((show.fromBangumi() ? "Bangumi 简介 · " : "") + (cached ? detailFailure==null?"显示缓存，正在更新…":"显示缓存 · 更新失败" : "简介已更新"));
                        });
                    } catch (Exception error) {
                        if (!cached) main.post(() -> {if(contentToken==contentGeneration)failed("详情格式与当前接口不匹配");});
                    }
                });
            }
            @Override public void failed(String error) {
                if (destroyed || contentToken!=contentGeneration) return;
                detailFailure=AccountSession.userFacingError(error);status.setText(detailFailure);
                if (overview.getText().toString().equals("正在读取番剧简介…")) {
                    overview.setText(AccountSession.requiresLogin(error) ? "暂时无法读取简介。" : "暂时无法读取简介。可返回列表重试，或在设置中检查接口。");
                }
                if (!episodesLoading && playback != null && !playback.episodesById(show.id) && playbackTitles.length == 0) {
                    selecting = false;
                    episodeStatus.setText("无法获取番剧标题 · 重新读取");
                    if (emptyEpisodeDialog != null && emptyEpisodeDialog.isShowing()) {
                        EpisodePicker.setEmptyStatus(emptyEpisodeDialog, "无法获取番剧标题 · 重新读取");
                    }
                }
            }
        });
    }
    private void loadRelated(String endpoint) {
        final int contentToken=contentGeneration;
        final HttpUrl endpointUrl=HttpUrl.get(endpoint);
        HttpUrl url=CatalogApi.related(endpointUrl,show.id);
        AccountSession account=new AccountSession(this);
        final String relatedScope=account.cacheScope(endpointUrl);
        final okhttp3.Request relatedRequest=account.scopedRequest(url,endpointUrl);
        relatedJob=repository.request(relatedRequest,true,new CatalogRepository.Listener(){
            public void loaded(byte[] bytes,boolean cached){
                repository.decode(()->{try{
                    java.util.List<Show> values=RelatedCodec.decode(bytes,show.id);
                    main.post(()->{
                        if(destroyed || contentToken!=contentGeneration || cached && relatedFresh)return;
                        if(!cached){relatedFresh=true;if(relatedScope.equals(new AccountSession(DetailActivity.this).cacheScope(endpointUrl)))repository.save(relatedRequest,bytes);}
                        relatedCandidates=values;displayRelated();
                    });
                }catch(java.io.IOException ignored){/* Related data is optional; do not interrupt detail or playback. */}});
            }
            public void failed(String message){/* Keep cached results if present; otherwise the entire section stays hidden. */}
        });
    }
    private void displayRelated(){
        java.util.List<Show> values=new Library(this).visible(RelatedSeries.filter(relatedCandidates,playbackTitles));
        relatedRevision++;pendingRelated=-1;
        if(values.isEmpty())savedRelatedFocus=false;
        final int content=contentGeneration;
        if(values.isEmpty() && relatedGrid.hasFocus() && (episodeDialog==null || !episodeDialog.isShowing()))play.requestFocus();
        if(!relatedAdapter.getCurrentList().equals(values))relatedAdapter.submitList(values,()->{
            if(!destroyed && content==contentGeneration && savedRelatedFocus && !values.isEmpty() && (episodeDialog==null || !episodeDialog.isShowing())){savedRelatedFocus=false;focusRelated(savedRelatedPosition,0);}
        });
        relatedBlock.setVisibility(values.isEmpty()?View.GONE:View.VISIBLE);restoreDetailScroll();
    }
    private void focusRelated(int position,int attempt) {
        if(destroyed || relatedAdapter.getItemCount()==0 || attempt>12){pendingRelated=-1;if(!destroyed)play.requestFocus();return;}
        int target=Math.max(0,Math.min(position,relatedAdapter.getItemCount()-1));pendingRelated=target;
        RecyclerView.ViewHolder holder=relatedGrid.findViewHolderForAdapterPosition(target);
        if(holder!=null){boolean focused=holder.itemView.requestFocus();pendingRelated=-1;if(!focused)play.requestFocus();return;}
        relatedGrid.scrollToPosition(target);
        final int revision=relatedRevision,content=contentGeneration;
        relatedGrid.postOnAnimation(()->{if(content==contentGeneration && revision==relatedRevision && pendingRelated==target)focusRelated(target,attempt+1);});
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if(episodeDialog!=null && episodeDialog.isShowing())return episodeDialog.dispatchKeyEvent(event);
        int key=event.getKeyCode();
        boolean direction=key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT || key==KeyEvent.KEYCODE_DPAD_UP || key==KeyEvent.KEYCODE_DPAD_DOWN;
        if(direction) {
            if(event.getAction()==KeyEvent.ACTION_DOWN){restoreDetailPosition=false;savedRelatedFocus=false;}
            View focus=getCurrentFocus();
            RecyclerView.ViewHolder holder=focus==null?null:relatedGrid.findContainingViewHolder(focus);
            if(holder!=null || pendingRelated>=0) {
                if(event.getAction()==KeyEvent.ACTION_DOWN) {
                    int position=pendingRelated>=0?pendingRelated:holder.getBindingAdapterPosition();
                    if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT)focusRelated(position+(key==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1),0);
                    else if(key==KeyEvent.KEYCODE_DPAD_UP){pendingRelated=-1;play.requestFocus();pageScroll.smoothScrollTo(0,0);}
                }
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_DOWN && (focus==play || focus==favorite) && relatedBlock.getVisibility()==View.VISIBLE) {
                if(event.getAction()==KeyEvent.ACTION_DOWN)focusRelated(relatedPosition,0);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }
    private boolean episodesLoading,episodesLoaded,episodeTitleMiss;
    private final java.util.Set<String> attemptedTitles = new java.util.HashSet<>();
    private AlertDialog emptyEpisodeDialog;
    private int episodeGeneration;
    private boolean loadEpisodes(){return loadEpisodes(false);}
    private boolean loadEpisodes(boolean onlyNewTitles) {
        if (playback == null || episodesLoading) return false;
        if (!playback.episodesById(show.id) && playbackTitles.length == 0) {
            episodesLoading = false;
            episodesLoaded = true;
            episodeTitleMiss = true;
            episodes = new java.util.ArrayList<>();
            if (detailFailure != null) selecting = false;
            String message = detailFailure != null ? "无法获取番剧标题 · 重新读取" : "正在读取剧集…";
            episodeStatus.setText(message);
            if (emptyEpisodeDialog != null && emptyEpisodeDialog.isShowing()) {
                EpisodePicker.setEmptyStatus(emptyEpisodeDialog, detailFailure != null ? message : "正在读取番剧信息…");
            }
            return false;
        }
        if (!onlyNewTitles) attemptedTitles.clear();
        final int token = episodeGeneration + 1;
        PlaybackApi.Task next = playback.episodes(show.id, playbackTitles, attemptedTitles, new PlaybackApi.Result<java.util.List<Episode>>() {
            @Override public void success(java.util.List<Episode> values) {
                if (destroyed || token != episodeGeneration) return;
                episodesLoading = false;
                episodesLoaded = true;
                episodeTitleMiss = values.isEmpty();
                episodes = values;
                android.util.Log.i("AniTVNet","kind=episodes stage=ui_ready count="+values.size());
                if (episodeTitleMiss && loadEpisodes(true)) return;
                updateEpisodeStatus();
                if (resumed && !isFinishing() && emptyEpisodeDialog != null && emptyEpisodeDialog.isShowing()) {
                    if (values.isEmpty()) {
                        EpisodePicker.setEmptyStatus(emptyEpisodeDialog, "暂无可播放剧集");
                    } else {
                        emptyEpisodeDialog.dismiss();
                        emptyEpisodeDialog = null;
                        selecting = true;
                    }
                }
                if(selecting){selecting=false;chooseEpisode();}
            }
            @Override public void error(String message) {
                if (destroyed || token != episodeGeneration) return;
                episodesLoading = false;
                episodeTitleMiss = PlaybackApi.titleMiss(message);
                if (episodeTitleMiss && loadEpisodes(true)) return;
                selecting = false;
                episodeStatus.setText(message + " · 点击选集播放重试");
                if (emptyEpisodeDialog != null && emptyEpisodeDialog.isShowing()) {
                    EpisodePicker.setEmptyStatus(emptyEpisodeDialog, message);
                }
            }
        });
        if (next == null) return false;
        episodeTask = next;
        episodeGeneration = token;
        episodesLoading = true;
        episodesLoaded = false;
        episodeTitleMiss = false;
        episodeStatus.setText("正在读取剧集…");
        if (emptyEpisodeDialog != null && emptyEpisodeDialog.isShowing()) {
            EpisodePicker.setEmptyStatus(emptyEpisodeDialog, "正在读取剧集…");
        }
        return true;
    }
    private int lastWatchedIndex(java.util.List<Episode> choices) {
        if (choices.isEmpty() || show == null || show.id <= 0) return -1;
        PlaybackHistory history = new PlaybackHistory(this);
        String progressKey = PlaybackHistory.progressKey(new Library(this).endpoint(), show.id);
        if (!history.hasProgress(progressKey)) return -1;
        int last = history.lastEpisode(progressKey, -1);
        for (int i = 0; i < choices.size(); i++) if (choices.get(i).number == last) return i;
        return -1;
    }
    static String formatEpisodeStatus(java.util.List<Episode> episodes, int checked) {
        if (episodes.isEmpty()) return "暂无剧集";
        if (checked < 0 || checked >= episodes.size()) return "共 " + episodes.size() + " 集";
        int regularCount = 0, minRegular = Integer.MAX_VALUE, maxRegular = 0, regularPos = 0;
        for (int i = 0; i < episodes.size(); i++) {
            Episode ep = episodes.get(i);
            if (ep.number < Episode.SPECIAL_NUMBER_START) {
                regularCount++;
                if (ep.number < minRegular) minRegular = ep.number;
                if (ep.number > maxRegular) maxRegular = ep.number;
                if (i <= checked) regularPos++;
            }
        }
        int specialCount = episodes.size() - regularCount;
        Episode watched = episodes.get(checked);
        if (watched.number >= Episode.SPECIAL_NUMBER_START || regularCount == 0) {
            return "上次看到 " + watched.label() + " · 共 " + episodes.size() + " 集";
        }
        if (minRegular == 1 && watched.number <= regularCount && maxRegular == regularCount) {
            return "上次看到 " + watched.number + "/" + regularCount + (specialCount > 0 ? " · 含 " + specialCount + " 篇特典" : "");
        }
        if (minRegular == 1 && watched.number <= maxRegular) {
            return "上次看到 " + watched.number + "/" + maxRegular + (specialCount > 0 ? " · 含 " + specialCount + " 篇特典" : "");
        }
        return "上次看到 第 " + watched.number + " 集（" + regularPos + "/" + regularCount + "）";
    }
    private void updateEpisodeStatus() {
        if (episodeStatus == null || !episodesLoaded) return;
        if (episodeTitleMiss && episodes.isEmpty() && playback != null && !playback.episodesById(show.id) && playbackTitles.length == 0) {
            episodeStatus.setText(detailFailure != null ? "无法获取番剧标题 · 重新读取" : "正在读取剧集…");
            return;
        }
        episodeStatus.setText(formatEpisodeStatus(episodes, lastWatchedIndex(episodes)));
    }
    private void chooseEpisode() {
        if (!resumed || isFinishing() || destroyed) return;
        savedRelatedFocus=false;restoreDetailPosition=false;pendingRelated=-1;
        if(!episodesLoaded){
            selecting=true;
            if(!episodesLoading && !loadEpisodes() && (detailFailure!=null || detailFresh)) selecting=false;
            return;
        }
        if(episodes.isEmpty()){
            episodeDialog=EpisodePicker.empty(this, show.title, this::retryEpisodeSelection);
            emptyEpisodeDialog = episodeDialog;
            episodeDialog.show();
            if (playback != null && !playback.episodesById(show.id) && playbackTitles.length == 0) {
                EpisodePicker.setEmptyStatus(episodeDialog, detailFailure != null ? "无法获取番剧标题 · 重新读取" : "正在读取番剧信息…");
            }
            return;
        }
        final java.util.List<Episode> choices=new java.util.ArrayList<>(episodes);
        int checked = lastWatchedIndex(choices);
        episodeDialog = EpisodePicker.create(this, show.title, Long.toString(show.id), choices, checked, checked >= 0, checked >= 0 ? "上次看到" : "", index -> { startActivity(new Intent(this, PlayerActivity.class).putExtra("showId", show.id).putExtra("r18",show.r18)
                    .putExtra("playbackTitles", playbackTitles).putExtra("image",show.image).putExtra("subtitle",show.subtitle).putExtra("title", show.title).putExtra("episode", choices.get(index).number)
                    .putExtra("episodeTitle", choices.get(index).named ? choices.get(index).title : ""));
        });
        episodeDialog.show();
    }
    private void retryEpisodeSelection() {
        selecting = true;
        if (detailFailure != null && playback != null && !playback.episodesById(show.id)
                && playbackTitles.length == 0) {
            detailFailure = null;
            status.setText("");
            episodeStatus.setText("正在读取番剧信息…");
            loadDetail(new Library(this), false);
            return;
        }
        loadEpisodes();
    }
    private void restoreDetailScroll(){
        if(!restoreDetailPosition || pageScroll==null)return;
        final int token=contentGeneration;pageScroll.post(()->{if(destroyed || !restoreDetailPosition || token!=contentGeneration || pageScroll==null)return;
            int available=Math.max(0,pageScroll.getChildAt(0).getHeight()-pageScroll.getHeight());
            pageScroll.scrollTo(0,savedDetailScroll);if(available>=savedDetailScroll)restoreDetailPosition=false;
        });
    }
    private void captureDetailPosition(){savedFavoritedInSession=favoritedInSession;savedHydratedFavoriteFields=hydratedFavoriteFields;if(pageScroll!=null){savedDetailScroll=pageScroll.getScrollY();savedRelatedPosition=relatedPosition;savedRelatedFocus=relatedGrid.hasFocus();}}
    private void releaseContent(){
        contentGeneration++;
        if(relatedJob!=null)relatedJob.cancel();if(job!=null)job.cancel();if(repository!=null)repository.close();
        if(episodeTask!=null)episodeTask.cancel();if(playback!=null)playback.close();
        if(episodeDialog!=null){episodeDialog.dismiss();episodeDialog=null;}emptyEpisodeDialog=null;main.removeCallbacksAndMessages(null);pendingRelated=-1;
        if(relatedGrid!=null)relatedGrid.setAdapter(null);relatedCandidates.clear();
        clearImages(getWindow().getDecorView());episodes.clear();
    }
    private void clearImages(View view){if(view instanceof ImageView)Glide.with(this).clear((ImageView)view);if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)clearImages(((ViewGroup)view).getChildAt(i));}
    @Override protected void onStop(){
        if(leavingForRelated){captureDetailPosition();releaseContent();contentReleased=true;setContentView(new android.widget.FrameLayout(this));
            relatedGrid=null;relatedAdapter=null;relatedBlock=null;pageScroll=null;poster=null;title=null;subtitle=null;play=null;episodeStatus=null;favorite=null;overview=null;status=null;}
        super.onStop();
    }
    @Override protected void onRestart(){super.onRestart();if(contentReleased){restoreDetailPosition=true;renderContent();restoreDetailScroll();}}
    @Override protected void onSaveInstanceState(Bundle state){captureDetailPosition();super.onSaveInstanceState(state);state.putInt("detail-scroll",savedDetailScroll);state.putInt("detail-related",savedRelatedPosition);state.putBoolean("detail-related-focus",savedRelatedFocus);state.putBoolean("detail-favorited-session",savedFavoritedInSession);state.putInt("detail-hydrated-favorite-fields",savedHydratedFavoriteFields);}
    private String value(String key) { String value = getIntent().getStringExtra(key); return value == null ? "" : value; }
    private int dp(float value) { return Ui.dp(this, value); }
    @Override protected void onResume() { super.onResume(); resumed = true; Ui.fullscreen(this); updateEpisodeStatus(); }
    @Override protected void onPause() {
        resumed = false;
        selecting = false;
        if (episodeDialog != null && episodeDialog.isShowing()) episodeDialog.dismiss();
        episodeDialog = null;
        emptyEpisodeDialog = null;
        super.onPause();
    }
    @Override protected void onDestroy() {
        destroyed=true;releaseContent();super.onDestroy();
    }
}
