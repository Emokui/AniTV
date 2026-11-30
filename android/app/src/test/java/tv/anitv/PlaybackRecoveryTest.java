package tv.anitv;

import static org.junit.Assert.*;
import static tv.anitv.RefreshRaceTest.*;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.ListView;
import android.widget.TextView;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, application=AniApp.class, instrumentedPackages={"tv.anitv"}, shadows=PlaybackUxTest.Engine.class)
public class PlaybackRecoveryTest {
    private final AniApp app = (AniApp)RuntimeEnvironment.getApplication();

    private Object state(Object activity, String name) {
        try { return field(activity, name); }
        catch (Exception e) { throw new AssertionError(e); }
    }

    private static void waitForGate(CountDownLatch gate) throws IOException {
        try {
            if (!gate.await(8, TimeUnit.SECONDS)) throw new IOException("test gate timeout");
        } catch (InterruptedException e) { throw new IOException(e); }
    }

    @Test public void lateEpisodeMissUsesAliasFromAlreadyLoadedDetail() throws Exception {
        CountDownLatch allowEmpty = new CountDownLatch(1);
        List<String> queries = new CopyOnWriteArrayList<>();
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request req = chain.request();
            if (req.url().encodedPath().contains("/detail/"))
                return response(req, "{\"id\":42,\"title\":\"中文名\",\"titles\":[\"原名\"]}", 200);
            if (req.url().encodedPath().equals("/vod/episode")) {
                String title = req.url().queryParameter("title");
                queries.add(title);
                if ("原名".equals(title)) return response(req, "[\"第1集\"]", 200);
                waitForGate(allowEmpty);
            }
            return response(req, "[]", 200);
        }).build());
        Intent intent = new Intent(app, DetailActivity.class).putExtra("id",42L).putExtra("title","中文名");
        try (ActivityController<DetailActivity> controller = Robolectric.buildActivity(DetailActivity.class, intent).setup()) {
            DetailActivity detail = controller.get();
            await(() -> Arrays.asList((String[])state(detail, "playbackTitles")).contains("原名"));
            ((android.view.View)state(detail, "play")).performClick();
            allowEmpty.countDown();
            await(() -> state(detail, "episodeDialog") != null);
            assertEquals(1, ((List<?>)state(detail, "episodes")).size());
            assertEquals(Arrays.asList("中文名", "原名"), queries);
        } finally { allowEmpty.countDown(); }
    }

    @Test public void timedOutEpisodeRequestStopsBeforeOtherAliases() throws Exception {
        List<String> queried = new CopyOnWriteArrayList<>();
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            queried.add(chain.request().url().queryParameter("title"));
            throw new SocketTimeoutException("timeout");
        }).build());
        try (PlaybackApi api = new PlaybackApi(app)) {
            AtomicReference<String> error = new AtomicReference<>();
            api.episodes(43, new String[]{"甲","乙","丙"}, new PlaybackApi.Result<List<Episode>>() {
                public void success(List<Episode> values) { fail(); }
                public void error(String message) { error.set(message); }
            });
            await(() -> error.get() != null);
            assertEquals(Collections.singletonList("甲"), queried);
        }
    }

    @Test public void upgradingKeepsLegacyFavoritesWithTheirOriginalEndpoint() {
        Library library = new Library(app);
        library.prefs.edit().clear().putString("endpoint", "https://a.example/")
                .putString("favorites", "[{\"id\":98,\"title\":\"番剧 A\"}]").commit();
        library = new Library(app);
        library.prefs.edit().putString("endpoint", "https://b.example").commit();
        assertFalse(library.contains(98));
        assertTrue(library.toggle(new Show(98,"番剧 B","","")));
        library.removeFavorites(Collections.singleton(98L));
        assertTrue(library.favorites().isEmpty());
        library.prefs.edit().putString("endpoint", "https://a.example").commit();
        assertEquals("番剧 A", library.favorites().get(0).title);
    }

    @Test public void restoredEndScreenWaitsForReplay() throws Exception {
        Intent intent = new Intent(app, PlayerActivity.class).putExtra("directUrl","http://127.0.0.1:1/show.mp4");
        Bundle saved = new Bundle();
        try (ActivityController<PlayerActivity> original = Robolectric.buildActivity(PlayerActivity.class,intent).setup()) {
            original.get().ended();
            original.saveInstanceState(saved);
        }
        try (ActivityController<PlayerActivity> restored = Robolectric.buildActivity(PlayerActivity.class,intent).create(saved).start().resume().visible()) {
            PlayerActivity player = restored.get();
            assertEquals(true, state(player, "finished"));
            assertTrue(((TextView)state(player, "status")).getText().toString().contains("确认重播"));
            PlaybackUxTest.Engine engine = Shadow.extract(state(player, "engine"));
            assertEquals(0, engine.openCalls);
            player.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY));
            assertEquals(false, state(player, "finished"));
            assertTrue(engine.playing);
        }
    }

    @Test public void slowAliasAppendsToOpenDrawerWithoutRestartingMedia() throws Exception {
        CountDownLatch slow = new CountDownLatch(1);
        String first = "{\"url\":\"http://127.0.0.1:1/a.mp4\",\"caption\":\"A\"}";
        String second = "{\"url\":\"http://127.0.0.1:1/b.mp4\",\"caption\":\"B\"}";
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request req = chain.request();
            if (req.url().encodedPath().equals("/vod/episode")) return response(req,"[\"第1集\"]",200);
            if ("慢".equals(req.url().queryParameter("title"))) {
                waitForGate(slow);
                return response(req, "[" + first + "," + second + "]", 200);
            }
            return response(req, "[" + first + "]", 200);
        }).build());
        Intent intent = new Intent(app,PlayerActivity.class).putExtra("showId",44L).putExtra("title","快")
                .putExtra("playbackTitles",new String[]{"慢","快"});
        try (ActivityController<PlayerActivity> controller = Robolectric.buildActivity(PlayerActivity.class,intent).setup().visible()) {
            PlayerActivity player = controller.get();
            player.surfaceCreated(null);
            PlaybackUxTest.Engine engine = Shadow.extract(state(player,"engine"));
            await(() -> engine.openCalls == 1);
            assertEquals("A", engine.lastOpened.caption);
            player.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
            idle();
            AlertDialog drawer = (AlertDialog)state(player,"dialog");
            ListView list = drawer.getListView();
            int cursor = list.getSelectedItemPosition();
            slow.countDown();
            await(() -> list.getCount() == 2);
            assertEquals(cursor, list.getSelectedItemPosition());
            assertEquals(0, list.getCheckedItemPosition());
            assertEquals(1, engine.openCalls);
            assertEquals("B", ((PlaySource)list.getItemAtPosition(1)).caption);
            list.performItemClick(null,1,1);
            idle();
            assertEquals("B", engine.lastOpened.caption);
        } finally { slow.countDown(); }
    }

    @Test public void legacyPlaceholderWaitsForDetailTitleBeforeGuestEpisodeQuery() throws Exception {
        CountDownLatch allowDetail = new CountDownLatch(1);
        List<String> queries = new CopyOnWriteArrayList<>();
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request req = chain.request();
            if (req.url().encodedPath().equals("/bangumi/detail/45")) {
                waitForGate(allowDetail);
                return response(req, "{\"id\":45,\"title\":\"真实番剧45\",\"titles\":[\"原名45\"]}", 200);
            }
            if (req.url().encodedPath().equals("/vod/episode")) {
                String title = req.url().queryParameter("title");
                queries.add(title);
                if ("真实番剧45".equals(title)) return response(req, "[\"第1集\",\"第2集\"]", 200);
                return response(req, "[]", 200);
            }
            return response(req, "[]", 200);
        }).build());
        Intent intent = new Intent(app, DetailActivity.class).putExtra("id", 45L).putExtra("title", "历史番剧 #45");
        try (ActivityController<DetailActivity> controller = Robolectric.buildActivity(DetailActivity.class, intent).setup().visible()) {
            DetailActivity detail = controller.get();
            idle();
            assertTrue("Must not query episodes with placeholder title before detail arrives", queries.isEmpty());
            assertEquals(true, state(detail, "episodesLoaded"));
            ((android.view.View) state(detail, "play")).performClick();
            idle();
            assertTrue("Still must not query with placeholder title", queries.isEmpty());
            AlertDialog empty = (AlertDialog) state(detail, "episodeDialog");
            assertNotNull(empty);
            assertTrue(empty.isShowing());
            TextView emptyMessage = empty.getWindow().getDecorView().findViewWithTag("episode-empty-message");
            assertEquals("正在读取番剧信息…", emptyMessage.getText().toString());
            allowDetail.countDown();
            await(() -> ((List<?>) state(detail, "episodes")).size() == 2);
            assertFalse(empty.isShowing());
            AlertDialog picker = (AlertDialog) state(detail, "episodeDialog");
            assertNotNull(picker);
            assertTrue(picker.isShowing());
            assertEquals(Collections.singletonList("真实番剧45"), queries);
        } finally { allowDetail.countDown(); }
    }

    @Test public void legacyPlaceholderCanRetryDetailFromEpisodePicker() throws Exception {
        AtomicInteger detailRequests = new AtomicInteger();
        List<String> queries = new CopyOnWriteArrayList<>();
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request req = chain.request();
            if (req.url().encodedPath().equals("/bangumi/detail/46")) {
                if (detailRequests.incrementAndGet() == 1) {
                    return response(req, "{\"message\":\"detail unavailable\"}", 500);
                }
                return response(req, "{\"id\":46,\"title\":\"真实番剧46\"}", 200);
            }
            if (req.url().encodedPath().equals("/vod/episode")) {
                queries.add(req.url().queryParameter("title"));
                return response(req, "[\"第1集\"]", 200);
            }
            return response(req, "[]", 200);
        }).build());
        Intent intent = new Intent(app, DetailActivity.class).putExtra("id", 46L).putExtra("title", "历史番剧 #46");
        try (ActivityController<DetailActivity> controller = Robolectric.buildActivity(DetailActivity.class, intent).setup().visible()) {
            DetailActivity detail = controller.get();
            await(() -> state(detail, "detailFailure") != null);
            assertTrue(queries.isEmpty());
            ((android.view.View) state(detail, "play")).performClick();
            idle();
            AlertDialog empty = (AlertDialog) state(detail, "episodeDialog");
            TextView message = empty.getWindow().getDecorView().findViewWithTag("episode-empty-message");
            assertTrue(message.getText().toString().contains("无法获取番剧标题"));
            empty.getWindow().getDecorView().findViewWithTag("episode-retry").performClick();
            await(() -> !((List<?>) state(detail, "episodes")).isEmpty());
            assertNotSame(empty, state(detail, "episodeDialog"));
            assertTrue(((AlertDialog) state(detail, "episodeDialog")).isShowing());
            assertEquals(2, detailRequests.get());
            assertEquals(Collections.singletonList("真实番剧46"), queries);
        }
    }

    @Test public void legacyPlaceholderKeepsWorkingAliasForPlaybackAfterDetailRefresh() throws Exception {
        CountDownLatch allowDetail = new CountDownLatch(1);
        List<String> episodeQueries = new CopyOnWriteArrayList<>();
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request req = chain.request();
            String path = req.url().encodedPath();
            if (path.equals("/bangumi/detail/48")) {
                waitForGate(allowDetail);
                return response(req, "{\"id\":48,\"title\":\"正式片名\"}", 200);
            }
            String title = req.url().queryParameter("title");
            if (path.equals("/vod/episode")) {
                episodeQueries.add(title);
                return response(req, "可播别名".equals(title) ? "[\"第1集\"]" : "[]", 200);
            }
            if (path.equals("/vod/get") && "可播别名".equals(title)) {
                return response(req, "[{\"url\":\"http://127.0.0.1:1/a.mp4\"}]", 200);
            }
            return response(req, "[]", 200);
        }).build());
        Intent intent = new Intent(app, DetailActivity.class).putExtra("id", 48L).putExtra("title", "历史番剧 #48")
                .putExtra("playbackTitles", new String[]{"可播别名", " 历史番剧 #48 "});
        try (ActivityController<DetailActivity> controller = Robolectric.buildActivity(DetailActivity.class, intent).setup().visible()) {
            DetailActivity detail = controller.get();
            await(() -> !((List<?>) state(detail, "episodes")).isEmpty());
            assertEquals(Collections.singletonList("可播别名"), episodeQueries);
            allowDetail.countDown();
            await(() -> (boolean) state(detail, "detailFresh"));
            String[] titles = (String[]) state(detail, "playbackTitles");
            assertArrayEquals(new String[]{"正式片名", "可播别名"}, titles);
            try (PlaybackApi playerApi = new PlaybackApi(detail)) {
                AtomicInteger sourceCount = new AtomicInteger(-1);
                playerApi.sources(48L, titles, new Episode(1, "", false), new PlaybackApi.Result<List<PlaySource>>() {
                    public void success(List<PlaySource> sources) { sourceCount.set(sources.size()); }
                    public void error(String message) { sourceCount.set(-2); }
                });
                await(() -> sourceCount.get() != -1);
                assertEquals(1, sourceCount.get());
            }
        } finally { allowDetail.countDown(); }
    }

    @Test public void legacyPlaceholderCustomEndpointLoadsSourcesWithoutCrashing() throws Exception {
        new Library(app).prefs.edit().putString("endpoint", "https://custom.example/").commit();
        List<String> paths = new CopyOnWriteArrayList<>();
        setHttp(new OkHttpClient.Builder().addInterceptor(chain -> {
            Request req = chain.request();
            paths.add(req.url().encodedPath());
            if (req.url().encodedPath().equals("/vod/47/1")) {
                return response(req, "[{\"url\":\"http://127.0.0.1:1/s.mp4\",\"caption\":\"自定义源\"}]", 200);
            }
            return response(req, "[]", 200);
        }).build());
        try (PlaybackApi api = new PlaybackApi(app)) {
            assertTrue(api.episodesById(47));
            AtomicReference<List<PlaySource>> got = new AtomicReference<>();
            AtomicReference<String> err = new AtomicReference<>();
            api.sources(47, new String[0], new Episode(1, "第1集"), new PlaybackApi.Result<List<PlaySource>>() {
                public void success(List<PlaySource> values) { got.set(values); }
                public void error(String message) { err.set(message); }
            });
            await(() -> got.get() != null || err.get() != null);
            assertNull(err.get());
            assertNotNull(got.get());
            assertEquals(1, got.get().size());
            assertEquals("自定义源", got.get().get(0).caption);
            assertTrue(paths.contains("/vod/47/1"));
        }
    }
}
