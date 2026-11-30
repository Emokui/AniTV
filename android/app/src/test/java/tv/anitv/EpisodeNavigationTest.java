package tv.anitv;

import static org.junit.Assert.*;
import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, application=AniApp.class, qualifiers="w960dp-h540dp-land")
public class EpisodeNavigationTest {
    @Test public void singleEpisodeSegmentUsesOneNumberAndDialogInheritsImmersiveFlags(){
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            Activity activity=controller.get();Ui.fullscreen(activity);
            List<Episode> episodes=new ArrayList<>();for(int i=1;i<=51;i++)episodes.add(new Episode(i,"番剧"));
            AlertDialog dialog=EpisodePicker.create(activity,"单集分段",episodes,50,index->{});dialog.show();layout(dialog);
            try{
                android.widget.TextView tab=dialog.getWindow().getDecorView().findViewWithTag("episode-page-1");assertEquals("51",tab.getText().toString());
                assertEquals(activity.getWindow().getDecorView().getSystemUiVisibility(),dialog.getWindow().getDecorView().getSystemUiVisibility());
                RecyclerView grid=dialog.getWindow().getDecorView().findViewWithTag("episode-grid");assertEquals(50,grid.getAdapter().getItemCount());assertEquals(1,grid.getAdapter().getItemId(0));
                tab.performClick();layout(dialog);assertEquals(1,grid.getAdapter().getItemCount());assertEquals(51,grid.getAdapter().getItemId(0));
                View order=dialog.getWindow().getDecorView().findViewWithTag("episode-order");order.requestFocus();
                order.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));layout(dialog);
                assertTrue(grid.findViewHolderForAdapterPosition(0).itemView.hasFocus());
            }finally{dialog.dismiss();}
        }
    }
    @Test public void thousandEpisodesOpenAtSortStartAndDescendingKeepsAbsoluteSelection() {
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()) {
            List<Episode> episodes=new ArrayList<>();for(int i=1;i<=1003;i++)episodes.add(new Episode(i,"番剧"));
            int[] selected={-1};AlertDialog dialog=EpisodePicker.create(controller.get(),"长篇",episodes,602,index->selected[0]=index);
            dialog.show();for(int i=0;i<3;i++)layout(dialog);
            try {
                RecyclerView grid=dialog.getWindow().getDecorView().findViewWithTag("episode-grid");
                assertEquals(50,grid.getAdapter().getItemCount());assertEquals(1,grid.getAdapter().getItemId(0));
                View initialOrder=dialog.getWindow().getDecorView().findViewWithTag("episode-order");assertTrue(initialOrder.hasFocus());
                initialOrder.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));layout(dialog);
                assertTrue(grid.findViewHolderForAdapterPosition(0).itemView.hasFocus());
                grid.findViewHolderForAdapterPosition(0).itemView.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP));
                assertTrue(dialog.getWindow().getDecorView().findViewWithTag("episode-page-0").hasFocus());
                View latest=dialog.getWindow().getDecorView().findViewWithTag("episode-order");latest.requestFocus();
                latest.performClick();for(int i=0;i<4;i++)layout(dialog);
                assertEquals(50,grid.getAdapter().getItemCount());assertEquals(1003,grid.getAdapter().getItemId(0));
                assertTrue(latest.hasFocus());latest.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));layout(dialog);
                View last=grid.findViewHolderForAdapterPosition(0).itemView;assertTrue(last.hasFocus());last.performClick();
                assertEquals(1002,selected[0]);assertFalse(dialog.isShowing());
            } finally {dialog.dismiss();}
        }
    }
    @Test public void descendingConanStartsAtLatestButPlayerKeepsCurrentSegment(){
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            Activity activity=controller.get();List<Episode> episodes=new ArrayList<>();for(int i=1;i<=1103;i++)episodes.add(new Episode(i,"第"+i+"集"));
            new Library(activity).prefs.edit().putBoolean("episode-order:"+new Library(activity).endpoint()+"|conan",true).commit();
            for(boolean current:new boolean[]{false,true}){
                AlertDialog dialog=EpisodePicker.create(activity,"名侦探柯南","conan",episodes,0,current,i->{});dialog.show();for(int i=0;i<3;i++)layout(dialog);
                RecyclerView grid=dialog.getWindow().getDecorView().findViewWithTag("episode-grid");assertEquals(current?3:1103,grid.getAdapter().getItemId(0));
                if(current)assertTrue(grid.findViewHolderForAdapterPosition(2).itemView.hasFocus());else{assertTrue(dialog.getWindow().getDecorView().findViewWithTag("episode-order").hasFocus());assertTrue(dialog.getWindow().getDecorView().findViewWithTag("episode-page-0").isSelected());}
                dialog.dismiss();
            }
        }
    }
    @Test public void segmentRequiresConfirmAndPageChangeDoesNotPlayAnotherEpisode() {
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()) {
            List<Episode> episodes=new ArrayList<>();for(int i=1;i<=120;i++)episodes.add(new Episode(i,"番剧"));
            int[] selected={-1};AlertDialog dialog=EpisodePicker.create(controller.get(),"分段",episodes,0,index->selected[0]=index);
            dialog.show();layout(dialog);
            try {
                RecyclerView grid=dialog.getWindow().getDecorView().findViewWithTag("episode-grid");
                View second=dialog.getWindow().getDecorView().findViewWithTag("episode-page-1");second.requestFocus();
                assertEquals(1,grid.getAdapter().getItemId(0));assertEquals(-1,selected[0]);
                second.performClick();for(int i=0;i<4;i++)layout(dialog);
                assertEquals(51,grid.getAdapter().getItemId(0));assertTrue(grid.findViewHolderForAdapterPosition(0).itemView.hasFocus());
                assertEquals(-1,selected[0]);grid.findViewHolderForAdapterPosition(0).itemView.performClick();assertEquals(50,selected[0]);
            } finally {dialog.dismiss();}
        }
    }
    @Test public void reverseCanToggleBackAndRemembersOrderWithoutChangingEpisodeIdentity(){
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            List<Episode> episodes=new ArrayList<>();for(int i=1;i<=1003;i++)episodes.add(new Episode(i,"番剧"));
            int[] selected={-1};AlertDialog dialog=EpisodePicker.create(controller.get(),"长篇",episodes,602,index->selected[0]=index);dialog.show();layout(dialog);
            View order=dialog.getWindow().getDecorView().findViewWithTag("episode-order");RecyclerView grid=dialog.getWindow().getDecorView().findViewWithTag("episode-grid");
            order.performClick();for(int i=0;i<3;i++)layout(dialog);
            assertEquals(1003,grid.getAdapter().getItemId(0));assertEquals(-1,selected[0]);
            order.performClick();for(int i=0;i<3;i++)layout(dialog);assertEquals(1,grid.getAdapter().getItemId(0));
            order.performClick();layout(dialog);dialog.dismiss();
            AlertDialog reopened=EpisodePicker.create(controller.get(),"长篇",episodes,602,index->selected[0]=index);reopened.show();for(int i=0;i<3;i++)layout(reopened);
            try{
                RecyclerView restored=reopened.getWindow().getDecorView().findViewWithTag("episode-grid");
                assertEquals(1003,restored.getAdapter().getItemId(0));
                View reopenedOrder=reopened.getWindow().getDecorView().findViewWithTag("episode-order");assertTrue(reopenedOrder.hasFocus());
                reopenedOrder.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));layout(reopened);
                assertTrue(restored.findViewHolderForAdapterPosition(0).itemView.hasFocus());
                restored.findViewHolderForAdapterPosition(0).itemView.performClick();assertEquals(1002,selected[0]);
            }finally{reopened.dismiss();}
        }
    }
    @Test public void orderIsPerShowAndSharedBetweenDetailAndPlayerUsingItsId(){
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            Activity activity=controller.get();List<Episode> episodes=new ArrayList<>();for(int i=1;i<=60;i++)episodes.add(new Episode(i,"番剧"));
            // The old global preference must not make a new show inherit another show's order.
            new Library(activity).prefs.edit().putBoolean("episode-descending",true).apply();
            AlertDialog first=EpisodePicker.create(activity,"番剧A","42",episodes,0,index->{});first.show();layout(first);
            android.widget.TextView firstOrder=first.getWindow().getDecorView().findViewWithTag("episode-order");assertTrue(firstOrder.hasFocus());assertEquals("正序 ↑",firstOrder.getText().toString());
            firstOrder.performClick();layout(first);assertTrue(firstOrder.hasFocus());first.dismiss();
            AlertDialog other=EpisodePicker.create(activity,"番剧B","43",episodes,0,index->{});other.show();layout(other);
            assertEquals("正序 ↑",((android.widget.TextView)other.getWindow().getDecorView().findViewWithTag("episode-order")).getText().toString());other.dismiss();
            AlertDialog same=EpisodePicker.create(activity,"番剧A的其他标题","42",episodes,0,index->{});same.show();layout(same);
            try{View order=same.getWindow().getDecorView().findViewWithTag("episode-order");assertTrue(order.hasFocus());assertEquals("倒序 ↓",((android.widget.TextView)order).getText().toString());}finally{same.dismiss();}
        }
    }
    @Test public void endpointSlashChangesPreserveBothLegacyOrderKeys() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Library library = new Library(activity);
            String base = Library.DEFAULT_ENDPOINT;
            library.prefs.edit().putString("endpoint", base + "/")
                    .putBoolean("episode-order:" + base + "|42", true)
                    .putBoolean("episode-order:" + base + "/|43", true).commit();
            List<Episode> episodes = new ArrayList<>();
            for (int i = 1; i <= 24; i++) episodes.add(new Episode(i, "测试剧集"));
            for (String id : new String[]{"42", "43"}) {
                AlertDialog dialog = EpisodePicker.create(activity, "番剧", id, episodes, 0, index -> {});
                dialog.show();
                android.widget.TextView order = dialog.getWindow().getDecorView().findViewWithTag("episode-order");
                assertEquals("倒序 ↓", order.getText().toString());
                dialog.dismiss();
            }
            library.prefs.edit().putString("endpoint", base).commit();
            assertTrue(library.prefs.getBoolean("episode-order:" + base + "|43", false));
        }
    }
    @Test public void episodeCountBoundariesControlOrderButtonAndSegmentSize(){
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            for(int count:new int[]{1,12,13,23,24,48,49,50,51}){
                List<Episode> episodes=new ArrayList<>();for(int i=1;i<=count;i++)episodes.add(new Episode(i,"番剧"));
                int[] selected={-1};String key="boundary:"+count;
                new Library(controller.get()).prefs.edit().putBoolean("episode-order:"+new Library(controller.get()).endpoint()+"|"+key,count<=12).apply();
                AlertDialog dialog=EpisodePicker.create(controller.get(),"分段测试",key,episodes,0,index->selected[0]=index);dialog.show();layout(dialog);
                try{
                    View order=dialog.getWindow().getDecorView().findViewWithTag("episode-order");
                    RecyclerView grid=dialog.getWindow().getDecorView().findViewWithTag("episode-grid");
                    int pageSize=count<=48?12:50;
                    assertEquals(Math.min(count,pageSize),grid.getAdapter().getItemCount());assertEquals(1,grid.getAdapter().getItemId(0));
                    if(count<=12){assertNull(order);assertTrue(grid.findViewHolderForAdapterPosition(0).itemView.hasFocus());}
                    else{
                        assertNotNull(order);assertTrue(order.hasFocus());
                        if(count>pageSize){
                            android.widget.TextView first=dialog.getWindow().getDecorView().findViewWithTag("episode-page-0");assertEquals("1–"+pageSize,first.getText().toString());
                            View second=dialog.getWindow().getDecorView().findViewWithTag("episode-page-1");assertNotNull(second);second.performClick();for(int i=0;i<3;i++)layout(dialog);
                            assertEquals(Math.min(pageSize,count-pageSize),grid.getAdapter().getItemCount());assertEquals(pageSize+1,grid.getAdapter().getItemId(0));
                        }
                        order.requestFocus();order.performClick();for(int i=0;i<3;i++)layout(dialog);
                        assertTrue(order.hasFocus());assertEquals(count,grid.getAdapter().getItemId(0));assertEquals(-1,selected[0]);
                        if(count>pageSize){android.widget.TextView first=dialog.getWindow().getDecorView().findViewWithTag("episode-page-0");assertEquals(count+"–"+(count-pageSize+1),first.getText().toString());}
                    }
                }finally{dialog.dismiss();}
            }
        }
    }
    private void layout(AlertDialog dialog) {
        View root=dialog.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(540,View.MeasureSpec.EXACTLY));
        root.layout(0,0,960,540);Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    @Test public void downFromRightColumnReachesIncompleteLastRowAndUpReturns() {
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()) {
            List<Episode> episodes=new ArrayList<>();for(int i=1;i<=6;i++)episodes.add(new Episode(i,"第"+i+"集",false,"https://example.org/ep.jpg",0,null));
            AlertDialog dialog=EpisodePicker.create(controller.get(),"导航测试",episodes,3,index->{});
            dialog.show();layout(dialog);
            try {
                RecyclerView grid=dialog.findViewById(android.R.id.content).findViewWithTag("episode-grid");
                View fourth=grid.findViewHolderForAdapterPosition(3).itemView;
                fourth.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));layout(dialog);
                View last=grid.findViewHolderForAdapterPosition(5).itemView;assertTrue(last.hasFocus());
                last.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP));layout(dialog);
                assertTrue(grid.findViewHolderForAdapterPosition(1).itemView.hasFocus());
            } finally {dialog.dismiss();}
        }
    }
    @Test public void detailShowsWatchedRatioAndOpensMatchingLongSeriesSegmentDirectly() throws Exception {
        AniApp app = (AniApp) org.robolectric.RuntimeEnvironment.getApplication();
        EpisodeCache.clear();
        CatalogRepository.clearEpisodeDisk(app.getCacheDir());
        PlaybackHistory history = new PlaybackHistory(app);
        history.clear();
        StringBuilder body = new StringBuilder("[");
        for (int i = 1; i <= 1280; i++) {
            if (i > 1) body.append(',');
            body.append("\"第").append(i).append("集\"");
        }
        body.append(']');
        final String episodesJson = body.toString();
        java.lang.reflect.Field http = AniApp.class.getDeclaredField("http");
        http.setAccessible(true);
        http.set(app, new okhttp3.OkHttpClient.Builder().addInterceptor(chain -> {
            String path = chain.request().url().encodedPath();
            String json = path.equals("/vod/episode") ? episodesJson
                    : path.equals("/bangumi/detail/42") ? "{\"id\":42,\"title\":\"名侦探柯南\",\"overview\":\"长篇简介\"}" : "[]";
            return new okhttp3.Response.Builder().request(chain.request()).code(200).message("OK")
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .body(okhttp3.ResponseBody.create(json, okhttp3.MediaType.get("application/json"))).build();
        }).build());
        android.content.Intent intent = new android.content.Intent(app, DetailActivity.class)
                .putExtra("id", 42L).putExtra("title", "名侦探柯南");

        // 1. Unwatched: shows only total count.
        try (ActivityController<DetailActivity> c = Robolectric.buildActivity(DetailActivity.class, intent).setup().visible()) {
            DetailActivity a = c.get();
            await(() -> (boolean) RefreshRaceTest.field(a, "episodesLoaded"));
            android.widget.TextView status = (android.widget.TextView) RefreshRaceTest.field(a, "episodeStatus");
            assertEquals("共 1280 集", status.getText().toString());
        }

        // 2. Watched episode 1165/1280: detail shows "上次看到 1165/1280", picker jumps straight to 1151-1200 & focuses 1165.
        history.save(PlaybackHistory.progressKey(new Library(app).endpoint(), 42L), 1165, 60000, 1440000);
        try (ActivityController<DetailActivity> c = Robolectric.buildActivity(DetailActivity.class, intent).setup().visible()) {
            DetailActivity a = c.get();
            await(() -> (boolean) RefreshRaceTest.field(a, "episodesLoaded"));
            android.widget.TextView status = (android.widget.TextView) RefreshRaceTest.field(a, "episodeStatus");
            assertEquals("上次看到 1165/1280", status.getText().toString());
            ((View) RefreshRaceTest.field(a, "play")).performClick();
            AlertDialog dialog = (AlertDialog) RefreshRaceTest.field(a, "episodeDialog");
            for (int i = 0; i < 6; i++) layout(dialog);
            try {
                RecyclerView grid = dialog.getWindow().getDecorView().findViewWithTag("episode-grid");
                assertEquals(50, grid.getAdapter().getItemCount());
                assertEquals(1151L, grid.getAdapter().getItemId(0));
                assertEquals(1165L, grid.getAdapter().getItemId(14));
                RecyclerView.ViewHolder watchedHolder = grid.findViewHolderForAdapterPosition(14);
                assertNotNull(watchedHolder);
                assertTrue(watchedHolder.itemView.hasFocus());
                android.widget.TextView number = (android.widget.TextView) RefreshRaceTest.field(watchedHolder, "number");
                assertTrue(number.getText().toString().contains("上次看到"));
                assertTrue(dialog.getWindow().getDecorView().findViewWithTag("episode-page-23").isSelected());

                // Switching away to segment 0 and back to segment 23 focuses episode 1165 again instead of 1151.
                dialog.getWindow().getDecorView().findViewWithTag("episode-page-0").performClick();
                for (int i = 0; i < 3; i++) layout(dialog);
                assertEquals(1L, grid.getAdapter().getItemId(0));
                dialog.getWindow().getDecorView().findViewWithTag("episode-page-23").performClick();
                for (int i = 0; i < 6; i++) layout(dialog);
                RecyclerView.ViewHolder returned = grid.findViewHolderForAdapterPosition(14);
                assertNotNull(returned);
                assertTrue(returned.itemView.hasFocus());

                // Pressing MENU on a deep card jumps immediately to the active segment tab, and pressing MENU/DOWN returns to the last focused card.
                View deepCard = returned.itemView;
                deepCard.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU));
                View activeTab = dialog.getWindow().getDecorView().findViewWithTag("episode-page-23");
                assertTrue(activeTab.hasFocus());
                activeTab.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU));
                for (int i = 0; i < 3; i++) layout(dialog);
                assertTrue(grid.findViewHolderForAdapterPosition(14).itemView.hasFocus());

                // Climbing up to row 0 (card index 2 = ep 1153), going UP to the segment tab, and pressing DOWN returns to row 0 (index 2) rather than jumping back to 14.
                for (int step = 0; step < 3; step++) {
                    View currentCard = dialog.getCurrentFocus();
                    currentCard.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));
                    layout(dialog);
                }
                assertTrue(grid.findViewHolderForAdapterPosition(2).itemView.hasFocus());
                grid.findViewHolderForAdapterPosition(2).itemView.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP));
                assertTrue(activeTab.hasFocus());
                activeTab.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN));
                layout(dialog);
                assertTrue(grid.findViewHolderForAdapterPosition(2).itemView.hasFocus());
            } finally {
                dialog.dismiss();
            }

            // 3. Returning to detail after watching episode 1168 refreshes episodeStatus on resume.
            c.pause();
            history.save(PlaybackHistory.progressKey(new Library(app).endpoint(), 42L), 1168, 10000, 1440000);
            c.resume();
            assertEquals("上次看到 1168/1280", status.getText().toString());
        }
    }
    @Test public void episodeStatusHandlesOffsetSequelSpecialsAndDeferredSegmentLayoutReveal() {
        // Offset sequel season (e.g. episodes 49..60, count 12) never produces "49/12".
        List<Episode> sequel = new ArrayList<>();
        for (int ep = 49; ep <= 60; ep++) sequel.add(new Episode(ep, "第" + ep + "集"));
        assertEquals("共 12 集", DetailActivity.formatEpisodeStatus(sequel, -1));
        assertEquals("上次看到 第 49 集（1/12）", DetailActivity.formatEpisodeStatus(sequel, 0));
        assertEquals("上次看到 第 60 集（12/12）", DetailActivity.formatEpisodeStatus(sequel, 11));

        // 12 regular episodes + 2 specials never reports "12/14".
        List<Episode> withSpecials = new ArrayList<>();
        for (int ep = 1; ep <= 12; ep++) withSpecials.add(new Episode(ep, "第" + ep + "集"));
        withSpecials.add(new Episode(Episode.SPECIAL_NUMBER_START, "OVA 01", true));
        withSpecials.add(new Episode(Episode.SPECIAL_NUMBER_START + 1, "OVA 02", true));
        assertEquals("上次看到 12/12 · 含 2 篇特典", DetailActivity.formatEpisodeStatus(withSpecials, 11));
        assertEquals("上次看到 OVA 01 · 共 14 集", DetailActivity.formatEpisodeStatus(withSpecials, 12));

        // Deferred onLayout reveal: creating EpisodePicker at episode 1165 calls reveal() while width==0; first layout pass reveals segment 23 automatically.
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            List<Episode> longSeries = new ArrayList<>();
            for (int i = 1; i <= 1280; i++) longSeries.add(new Episode(i, "第" + i + "集"));
            AlertDialog dialog = EpisodePicker.create(controller.get(), "延迟布局测试", "deferred-strip", longSeries, 1164, true, "上次看到", i -> {});
            // Force dialog view creation without running layout yet:
            dialog.create();
            android.widget.HorizontalScrollView strip = dialog.getWindow().getDecorView().findViewWithTag("episode-segments");
            assertEquals(0, strip.getWidth());
            assertEquals(0, strip.getScrollX());
            // Perform the first measure + layout pass without calling dialog.show() (proving SegmentStrip.onLayout alone reveals pendingTarget):
            layout(dialog);
            View targetTab = dialog.getWindow().getDecorView().findViewWithTag("episode-page-23");
            int viewport = strip.getWidth() - strip.getPaddingLeft() - strip.getPaddingRight();
            assertTrue(strip.getScrollX() > 0);
            assertTrue(targetTab.getLeft() >= strip.getScrollX());
            assertTrue(targetTab.getRight() <= strip.getScrollX() + viewport);
        }
    }
    @Test public void segmentStripKeepsLeftTabsVisibleUntilRightEdgeOverflow() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            List<Episode> episodes = new ArrayList<>();
            for (int i = 1; i <= 1200; i++) episodes.add(new Episode(i, "第" + i + "集"));
            AlertDialog dialog = EpisodePicker.create(controller.get(), "长篇分段滚动", "strip-test", episodes, 0, false, index -> {});
            dialog.show();
            for (int i = 0; i < 3; i++) layout(dialog);
            try {
                View root = dialog.getWindow().getDecorView();
                android.widget.HorizontalScrollView strip = root.findViewWithTag("episode-segments");
                int viewport = strip.getWidth() - strip.getPaddingLeft() - strip.getPaddingRight();
                assertTrue(viewport > 0);
                assertEquals(0, strip.getScrollX());

                // Moving right across tabs that still fit inside the initial viewport must NOT scroll left tabs away.
                int lastFitting = 0;
                for (int i = 0; i < 24; i++) {
                    View tab = root.findViewWithTag("episode-page-" + i);
                    if (tab.getRight() <= viewport) lastFitting = i;
                    else break;
                }
                assertTrue("Expected at least 2 segment tabs to fit in initial viewport", lastFitting >= 1);
                View current = root.findViewWithTag("episode-page-0");
                current.requestFocus();
                for (int i = 0; i < lastFitting; i++) {
                    current.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
                    current = root.findViewWithTag("episode-page-" + (i + 1));
                    assertTrue(current.hasFocus());
                    assertEquals("Tab " + (i + 1) + " fits in viewport and must not hide leftmost tab", 0, strip.getScrollX());
                }

                // Moving one more step past the right edge scrolls by only the minimal overflow.
                int overflowIndex = lastFitting + 1;
                current.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
                View overflowTab = root.findViewWithTag("episode-page-" + overflowIndex);
                assertTrue(overflowTab.hasFocus());
                int expectedScroll = overflowTab.getRight() - viewport;
                assertEquals(expectedScroll, strip.getScrollX());
                assertTrue(expectedScroll > 0);

                // Moving back left to a tab still visible keeps scrollX unchanged until crossing the left edge.
                overflowTab.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
                View prevTab = root.findViewWithTag("episode-page-" + lastFitting);
                assertTrue(prevTab.hasFocus());
                if (prevTab.getLeft() >= expectedScroll) {
                    assertEquals(expectedScroll, strip.getScrollX());
                }
            } finally {
                dialog.dismiss();
            }
        }
    }
    @Test public void descendingWithoutHistoryAndFocusCurrentStaysOnFirstSegment() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            List<Episode> episodes = new ArrayList<>();
            for (int i = 1; i <= 120; i++) episodes.add(new Episode(i, "第" + i + "集"));
            new Library(activity).prefs.edit().putBoolean("episode-order:" + new Library(activity).endpoint() + "|no-hist", true).commit();
            AlertDialog dialog = EpisodePicker.create(activity, "无历史倒序", "no-hist", episodes, -1, true, index -> {});
            dialog.show();
            for (int i = 0; i < 3; i++) layout(dialog);
            try {
                RecyclerView grid = dialog.getWindow().getDecorView().findViewWithTag("episode-grid");
                assertEquals(120L, grid.getAdapter().getItemId(0));
                assertTrue(grid.findViewHolderForAdapterPosition(0).itemView.hasFocus());
            } finally {
                dialog.dismiss();
            }
        }
    }
    private interface Ready { boolean ok() throws Exception; }
    private void await(Ready ready) throws Exception {
        long end = System.nanoTime() + 5_000_000_000L;
        while (!ready.ok() && System.nanoTime() < end) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertTrue(ready.ok());
    }
}
