package tv.anitv;

import static org.junit.Assert.*;
import android.app.Activity;
import android.app.AlertDialog;
import android.view.Gravity;
import android.view.WindowManager;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28, manifest=Config.NONE)
public class SourcePickerTest {
    @Test public void drawerUsesRightQuarterAndSelectionKeepsOriginalIndex() throws Exception {
        try (MockWebServer server = new MockWebServer(); ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()) {
            server.enqueue(new MockResponse().setBody("v"));server.enqueue(new MockResponse().setBody("v"));
            Activity activity=controller.get(); AtomicInteger selected=new AtomicInteger(-1);
            AlertDialog dialog=SourcePicker.create(activity,Arrays.asList(
                    new PlaySource(server.url("/a").toString(),"线路 A 1080P","",Collections.emptyMap()),
                    new PlaySource(server.url("/b").toString(),"线路 B","",Collections.emptyMap())),1,"1920×1080",selected::set);
            dialog.show();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            try {
                WindowManager.LayoutParams params=dialog.getWindow().getAttributes();
                assertEquals(Math.round(activity.getResources().getDisplayMetrics().widthPixels*.25f),params.width);
                assertEquals(WindowManager.LayoutParams.MATCH_PARENT,params.height);
                assertEquals(Gravity.RIGHT|Gravity.TOP,params.gravity);
                assertEquals(1,dialog.getListView().getCheckedItemPosition());
                android.view.View first=dialog.getListView().getAdapter().getView(0,null,dialog.getListView());
                android.view.View current=dialog.getListView().getAdapter().getView(1,null,dialog.getListView());
                assertEquals("1080P",((android.widget.TextView)first.findViewWithTag("source-resolution")).getText().toString());
                assertEquals("1920×1080",((android.widget.TextView)current.findViewWithTag("source-resolution")).getText().toString());
                dialog.getListView().performItemClick(null,0,0);
                assertEquals(0,selected.get());assertFalse(dialog.isShowing());
            } finally {dialog.dismiss(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();}
        }
    }
    private void layout(AlertDialog dialog){
        android.view.View root=dialog.getWindow().getDecorView();
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(dialog.getWindow().getAttributes().width,android.view.View.MeasureSpec.EXACTLY),android.view.View.MeasureSpec.makeMeasureSpec(540,android.view.View.MeasureSpec.EXACTLY));
        root.layout(0,0,dialog.getWindow().getAttributes().width,540);org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    private void key(AlertDialog dialog,int key){
        dialog.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,key));
        dialog.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,key));
    }
    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi")
    public void confirmsTheNewSourceImmediatelyAfterJumpOrRepeatedDown() {
        try (ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            java.util.List<PlaySource> sources = new java.util.ArrayList<>();
            for (int i = 0; i < 30; i++) {
                sources.add(new PlaySource("http://127.0.0.1:1/" + i, "线路 " + i, "", Collections.emptyMap()));
            }
            int[] keys = {android.view.KeyEvent.KEYCODE_MOVE_END, android.view.KeyEvent.KEYCODE_PAGE_DOWN,
                    android.view.KeyEvent.KEYCODE_DPAD_DOWN};
            for (int jump : keys) {
                AtomicInteger selected = new AtomicInteger(-1);
                AlertDialog dialog = SourcePicker.create(controller.get(), sources, 0, selected::set);
                dialog.show();
                layout(dialog);
                layout(dialog);
                int presses = jump == android.view.KeyEvent.KEYCODE_DPAD_DOWN ? 9 : 1;
                for (int i = 0; i < presses; i++) key(dialog, jump);
                int cursor = dialog.getListView().getSelectedItemPosition();
                assertTrue(cursor > 0);
                if (jump == android.view.KeyEvent.KEYCODE_MOVE_END) assertEquals(29, cursor);
                if (jump == android.view.KeyEvent.KEYCODE_DPAD_DOWN) assertEquals(9, cursor);
                key(dialog, android.view.KeyEvent.KEYCODE_DPAD_CENTER);
                assertEquals(cursor, selected.get());
                assertFalse(dialog.isShowing());
            }
        }
    }

    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void navigatingLongListNeverWrapsOrChangesPlayingSourceWithoutConfirm()throws Exception{
        try(MockWebServer server=new MockWebServer();ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup().visible()){
            java.util.List<PlaySource> sources=new java.util.ArrayList<>();
            for(int i=0;i<40;i++){server.enqueue(new MockResponse().setBody("v"));sources.add(new PlaySource(server.url("/"+i).toString(),"线路 "+i+" 1080P","",Collections.emptyMap()));}
            AtomicInteger selected=new AtomicInteger(-1);AlertDialog dialog=SourcePicker.create(controller.get(),sources,0,selected::set);dialog.show();layout(dialog);
            try{
                int presses=0;
                while(dialog.getListView().getSelectedItemPosition()<39 && presses++<160){
                    int before=dialog.getListView().getSelectedItemPosition();
                    key(dialog,android.view.KeyEvent.KEYCODE_DPAD_DOWN);layout(dialog);
                    int after=dialog.getListView().getSelectedItemPosition();
                    assertTrue("Down must not reset the absolute index or skip sources",after>=before && after<=before+1);
                    assertTrue("Focused rows must not be pinned at the top",after<4 || dialog.getListView().getFirstVisiblePosition()<after);
                    assertEquals(0,dialog.getListView().getCheckedItemPosition());assertEquals(-1,selected.get());
                }
                assertEquals("Repeated down must reach the last source",39,dialog.getListView().getSelectedItemPosition());
                key(dialog,android.view.KeyEvent.KEYCODE_DPAD_DOWN);layout(dialog);assertEquals(39,dialog.getListView().getSelectedItemPosition());
                presses=0;
                while(dialog.getListView().getSelectedItemPosition()>31 && presses++<40){
                    int before=dialog.getListView().getSelectedItemPosition();key(dialog,android.view.KeyEvent.KEYCODE_DPAD_UP);layout(dialog);
                    int after=dialog.getListView().getSelectedItemPosition();assertTrue(after<=before && after>=before-1);
                }
                assertEquals(31,dialog.getListView().getSelectedItemPosition());
                key(dialog,android.view.KeyEvent.KEYCODE_DPAD_CENTER);assertEquals(31,selected.get());assertFalse(dialog.isShowing());
            }finally{dialog.dismiss();}
        }
    }
    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void downKeepsTopRowVisibleUntilViewportBottomOverflow() throws Exception {
        try (MockWebServer server = new MockWebServer(); ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            java.util.List<PlaySource> sources = new java.util.ArrayList<>();
            for (int i = 0; i < 20; i++) {
                server.enqueue(new MockResponse().setBody("v"));
                sources.add(new PlaySource(server.url("/" + i).toString(), "线路 " + i + " 1080P", "", Collections.emptyMap()));
            }
            AlertDialog dialog = SourcePicker.create(controller.get(), sources, 0, index -> {});
            dialog.show();
            layout(dialog);
            layout(dialog);
            try {
                android.widget.ListView list = dialog.getListView();
                int viewportTop = list.getClipToPadding() ? list.getPaddingTop() : 0;
                int viewportBottom = list.getClipToPadding() ? list.getHeight() - list.getPaddingBottom() : list.getHeight();
                assertTrue(viewportBottom > viewportTop);
                assertEquals(0, list.getFirstVisiblePosition());
                int initialTop = list.getChildAt(0).getTop();
                int lastFullyVisible = 0;
                for (int i = 0; i < list.getChildCount(); i++) {
                    android.view.View child = list.getChildAt(i);
                    if (child.getTop() >= viewportTop && child.getBottom() <= viewportBottom) lastFullyVisible = i;
                    else break;
                }
                assertTrue("Expected at least 2 rows to fit in initial viewport", lastFullyVisible >= 1);

                // Moving down across rows that fit in the initial viewport must NOT scroll the first row away.
                for (int i = 1; i <= lastFullyVisible; i++) {
                    key(dialog, android.view.KeyEvent.KEYCODE_DPAD_DOWN);
                    layout(dialog);
                    assertEquals(i, list.getSelectedItemPosition());
                    assertEquals("Row " + i + " fits in viewport and must not hide top row", 0, list.getFirstVisiblePosition());
                    assertEquals("Row " + i + " must not shift top row upward", initialTop, list.getChildAt(0).getTop());
                }

                // Moving one more step past the bottom edge scrolls only enough to reveal the overflowing row.
                int overflow = lastFullyVisible + 1;
                key(dialog, android.view.KeyEvent.KEYCODE_DPAD_DOWN);
                layout(dialog);
                assertEquals(overflow, list.getSelectedItemPosition());
                int firstAfterOverflow = list.getFirstVisiblePosition();
                int topAfterOverflow = list.getChildAt(0).getTop();
                assertTrue("Overflowing bottom edge must scroll list down", firstAfterOverflow > 0 || topAfterOverflow < initialTop);
                android.view.View focused = list.getChildAt(overflow - firstAfterOverflow);
                assertNotNull(focused);
                assertTrue(focused.getBottom() <= viewportBottom);
                assertTrue(focused.getTop() >= viewportTop);

                // Moving back up to a row still fully visible must NOT scroll the list.
                key(dialog, android.view.KeyEvent.KEYCODE_DPAD_UP);
                layout(dialog);
                assertEquals(lastFullyVisible, list.getSelectedItemPosition());
                assertEquals(firstAfterOverflow, list.getFirstVisiblePosition());
                assertEquals(topAfterOverflow, list.getChildAt(0).getTop());
            } finally {
                dialog.dismiss();
            }
        }
    }

    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void openingWithVisibleSelectedSourceKeepsTopRowVisible() throws Exception {
        try (MockWebServer server = new MockWebServer(); ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            java.util.List<PlaySource> sources = new java.util.ArrayList<>();
            for (int i = 0; i < 20; i++) {
                server.enqueue(new MockResponse().setBody("v"));
                sources.add(new PlaySource(server.url("/" + i).toString(), "线路 " + i + " 1080P", "", Collections.emptyMap()));
            }
            // Selected source 1 fits inside the initial viewport, so row 0 must stay visible at the top.
            AlertDialog dialog = SourcePicker.create(controller.get(), sources, 1, index -> {});
            dialog.show();
            layout(dialog);
            layout(dialog);
            try {
                android.widget.ListView list = dialog.getListView();
                int viewportTop = list.getClipToPadding() ? list.getPaddingTop() : 0;
                assertEquals(1, list.getSelectedItemPosition());
                assertEquals(1, list.getCheckedItemPosition());
                assertEquals("Opening on an in-viewport source must not hide row 0", 0, list.getFirstVisiblePosition());
                assertTrue("Row 0 must remain completely visible at the top", list.getChildAt(0).getTop() >= viewportTop);
            } finally {
                dialog.dismiss();
            }

            // Selected source 12 is below the initial viewport, so it must scroll minimally to reveal row 12 inside the viewport.
            for (int i = 0; i < 20; i++) server.enqueue(new MockResponse().setBody("v"));
            AlertDialog deep = SourcePicker.create(controller.get(), sources, 12, index -> {});
            deep.show();
            layout(deep);
            layout(deep);
            try {
                android.widget.ListView list = deep.getListView();
                int viewportTop = list.getClipToPadding() ? list.getPaddingTop() : 0;
                int viewportBottom = list.getClipToPadding() ? list.getHeight() - list.getPaddingBottom() : list.getHeight();
                assertEquals(12, list.getSelectedItemPosition());
                int idx = 12 - list.getFirstVisiblePosition();
                assertTrue("Focused row 12 must be attached", idx >= 0 && idx < list.getChildCount());
                android.view.View focused = list.getChildAt(idx);
                assertTrue(focused.getTop() >= viewportTop);
                assertTrue(focused.getBottom() <= viewportBottom);
                assertTrue("Deep selection must show preceding rows above it", list.getFirstVisiblePosition() < 12);
            } finally {
                deep.dismiss();
            }
        }
    }

    @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void downOntoTwoLineCaptionAlignsWithinViewportWithoutClipping() throws Exception {
        try (MockWebServer server = new MockWebServer(); ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            java.util.List<PlaySource> sources = new java.util.ArrayList<>();
            for (int i = 0; i < 12; i++) {
                server.enqueue(new MockResponse().setBody("v"));
                String caption = (i % 2 == 1)
                        ? "超长两行测试线路名称用于验证非等高行底部对齐第 " + i + " 号高码率 1080P"
                        : "线路 " + i;
                sources.add(new PlaySource(server.url("/" + i).toString(), caption, "", Collections.emptyMap()));
            }
            AlertDialog dialog = SourcePicker.create(controller.get(), sources, 0, index -> {});
            dialog.show();
            layout(dialog);
            layout(dialog);
            try {
                android.widget.ListView list = dialog.getListView();
                int viewportTop = list.getClipToPadding() ? list.getPaddingTop() : 0;
                int viewportBottom = list.getClipToPadding() ? list.getHeight() - list.getPaddingBottom() : list.getHeight();
                for (int i = 1; i < sources.size(); i++) {
                    key(dialog, android.view.KeyEvent.KEYCODE_DPAD_DOWN);
                    layout(dialog);
                    layout(dialog);
                    assertEquals(i, list.getSelectedItemPosition());
                    int idx = i - list.getFirstVisiblePosition();
                    assertTrue(idx >= 0 && idx < list.getChildCount());
                    android.view.View focused = list.getChildAt(idx);
                    assertTrue("Row " + i + " top must be inside viewport", focused.getTop() >= viewportTop);
                    assertTrue("Row " + i + " bottom must not clip past viewport", focused.getBottom() <= viewportBottom);
                }
            } finally {
                dialog.dismiss();
            }
        }
    }

}
