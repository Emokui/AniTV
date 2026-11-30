package tv.anitv;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;
import java.util.List;

/** Right-side source drawer with a stable source order during asynchronous probes. */
final class SourcePicker {
    interface Selection { void selected(int index); }
    private interface ActiveUpdater { void update(int selected, boolean failed); }
    private static final java.util.Map<AlertDialog, ActiveUpdater> UPDATERS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private interface AppendRows { void append(List<PlaySource> rows); }
    static void append(AlertDialog dialog, List<PlaySource> rows) {
        if (dialog == null || !dialog.isShowing()) return;
        Object listener = dialog.getWindow().getDecorView().getTag();
        if (listener instanceof AppendRows) ((AppendRows)listener).append(rows);
    }
    private SourcePicker() {}
    static void updateActive(AlertDialog dialog, int selected, boolean failed) {
        ActiveUpdater updater = dialog == null ? null : UPDATERS.get(dialog);
        if (updater != null) updater.update(selected, failed);
    }
    static AlertDialog create(Activity activity, List<PlaySource> sources, int selected, Selection selection) {
        return create(activity, sources, selected, "", false, selection);
    }
    static AlertDialog create(Activity activity, List<PlaySource> sources, int selected, String currentResolution, Selection selection) {
        return create(activity, sources, selected, currentResolution, false, selection);
    }
    static AlertDialog create(Activity activity, List<PlaySource> initial, int selected, String currentResolution, boolean initialFailed, Selection selection) {
        List<PlaySource> sources = new java.util.ArrayList<>(initial);
        int safeCursor = sources.isEmpty() ? -1 : Math.max(0, Math.min(selected, sources.size() - 1));
        final int[] active = {initialFailed ? -1 : selected};
        final int[] cursor = {safeCursor};
        final boolean[] userMoved = {false};
        final boolean[] initialRevealPending = {safeCursor > 0};
        List<String> resolutions = new java.util.ArrayList<>();
        for (int i = 0; i < sources.size(); i++) {
            resolutions.add(i == active[0] && !currentResolution.isEmpty() ? currentResolution : sources.get(i).resolutionLabel());
        }
        SourceLatency probes = new SourceLatency();
        List<SourceLatency.Result> results = new java.util.ArrayList<>(java.util.Collections.nCopies(sources.size(), SourceLatency.Result.pending()));
        ArrayAdapter<PlaySource> adapter = new ArrayAdapter<PlaySource>(activity, android.R.layout.simple_list_item_single_choice, sources) {
            @Override public boolean hasStableIds() { return true; }
            @Override public long getItemId(int position) { return position; }
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                SourceRow row = convertView instanceof SourceRow ? (SourceRow) convertView : new SourceRow(activity);
                row.caption.setText(sources.get(position).displayCaption);
                row.resolution.setText(resolutions.get(position));
                row.setSelected(position == cursor[0]);
                row.updateLatency(results.get(position), position == active[0]);
                return row;
            }
        };
        String current = initialFailed ? "当前线路不可用 · 请选择线路"
                : (active[0] >= 0 && active[0] < sources.size() ? "正在使用 · " + sources.get(active[0]).displayCaption : null);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setCustomTitle(PlayerDrawer.header(activity,"播放线路",activity.getString(R.string.source_count, sources.size()),current))
                .setSingleChoiceItems(adapter, active[0], (d, index) -> { selection.selected(index); d.dismiss(); }).create();
        UPDATERS.put(dialog, (nextSelected, failed) -> {
            int previous = active[0];
            active[0] = failed ? -1 : nextSelected;
            if (previous >= 0 && previous < sources.size()) {
                resolutions.set(previous, sources.get(previous).resolutionLabel());
            }
            if (active[0] >= 0 && active[0] < sources.size()) {
                resolutions.set(active[0], sources.get(active[0]).resolutionLabel());
            }
            View decor = dialog.getWindow() == null ? null : dialog.getWindow().getDecorView();
            TextView summary = decor == null ? null : decor.findViewWithTag("drawer-current-summary");
            if (summary != null) {
                if (failed) {
                    summary.setText("当前线路不可用 · 请选择线路");
                    summary.setVisibility(View.VISIBLE);
                } else if (active[0] >= 0 && active[0] < sources.size()) {
                    summary.setText("正在使用 · " + sources.get(active[0]).displayCaption);
                    summary.setVisibility(View.VISIBLE);
                } else {
                    summary.setText("");
                    summary.setVisibility(View.GONE);
                }
            }
            ListView list = dialog.getListView();
            if (list != null) {
                if (active[0] >= 0 && active[0] < sources.size()) {
                    list.setItemChecked(active[0], true);
                    if (!userMoved[0]) {
                        initialRevealPending[0] = false;
                        revealSelection(activity, list, cursor, active[0], sources.size());
                    }
                } else {
                    list.clearChoices();
                }
                for (int child = 0; child < list.getChildCount(); child++) {
                    int pos = list.getFirstVisiblePosition() + child;
                    View row = list.getChildAt(child);
                    row.setSelected(pos == cursor[0]);
                    if (row instanceof android.widget.Checkable) ((android.widget.Checkable) row).setChecked(pos == active[0]);
                    if (row instanceof SourceRow && pos >= 0 && pos < sources.size()) {
                        SourceRow sourceRow = (SourceRow) row;
                        sourceRow.resolution.setText(resolutions.get(pos));
                        sourceRow.updateLatency(results.get(pos), pos == active[0]);
                    }
                }
            }
        });
        PlayerDrawer.configureWindow(activity,dialog);
        boolean[] probesStarted = {false};
        SourceLatency.Listener measured = (index, result) -> activity.runOnUiThread(() -> {
            if (!dialog.isShowing()) return;
            results.set(index, result);
            ListView list = dialog.getListView();
            View row = list.getChildAt(index - list.getFirstVisiblePosition());
            if (row instanceof SourceRow) ((SourceRow) row).updateLatency(result, index == active[0]);
        });
        dialog.getWindow().getDecorView().setTag((AppendRows) rows -> {
            int offset = sources.size();
            for (PlaySource row : rows) {
                resolutions.add(row.resolutionLabel());
                results.add(SourceLatency.Result.pending());
            }
            adapter.addAll(rows);
            View subtitle = dialog.getWindow().getDecorView().findViewWithTag("drawer-description");
            if (subtitle instanceof TextView) ((TextView)subtitle).setText(activity.getString(R.string.source_count, sources.size()));
            if (probesStarted[0]) probes.start(rows, (i, result) -> measured.measured(offset + i, result));
        });
        dialog.setOnShowListener(ignored -> {
            PlayerDrawer.style(activity, dialog, 0);
            dialog.getWindow().getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) { }
                @Override public void onViewDetachedFromWindow(View view) { UPDATERS.remove(dialog); probes.close(); }
            });
            ListView list = dialog.getListView();
            if (active[0] >= 0 && active[0] < sources.size()) {
                list.setItemChecked(active[0], true);
            } else {
                list.clearChoices();
            }
            if (cursor[0] == 0 && !sources.isEmpty()) {
                list.setSelection(0);
            }
            list.requestFocus();
            if (initialRevealPending[0]) {
                list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                        if (b <= t || list.getChildCount() == 0) return;
                        list.removeOnLayoutChangeListener(this);
                        if (initialRevealPending[0]) {
                            initialRevealPending[0] = false;
                            revealSelection(activity, list, cursor, cursor[0], sources.size());
                        }
                    }
                });
            }
            list.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                    if (initialRevealPending[0]) return;
                    if (position != cursor[0]) userMoved[0] = true;
                    cursor[0] = position;
                    for (int child = 0; child < list.getChildCount(); child++)
                        list.getChildAt(child).setSelected(list.getFirstVisiblePosition() + child == position);
                }
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
            });
            list.setOnKeyListener((view, key, event) -> {
                if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        initialRevealPending[0] = false;
                        userMoved[0] = true;
                        if (!sources.isEmpty()) {
                            int position = cursor[0] >= 0 ? cursor[0] : Math.max(0, list.getSelectedItemPosition());
                            int next = Math.max(0, Math.min(sources.size() - 1, position + (key == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1)));
                            revealSelection(activity, list, cursor, next, sources.size());
                        }
                    }
                    return true;
                }
                if (event.getAction() == KeyEvent.ACTION_DOWN && (key == KeyEvent.KEYCODE_PAGE_UP
                        || key == KeyEvent.KEYCODE_PAGE_DOWN
                        || key == KeyEvent.KEYCODE_MOVE_HOME || key == KeyEvent.KEYCODE_MOVE_END)) {
                    initialRevealPending[0] = false;
                    userMoved[0] = true;
                    boolean handled = list.onKeyDown(key, event);
                    int selectedPosition = list.getSelectedItemPosition();
                    if (selectedPosition >= 0) {
                        cursor[0] = selectedPosition;
                        PlayerDrawer.highlight(list, selectedPosition);
                    }
                    return handled;
                }
                if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                        int position = cursor[0] >= 0 ? cursor[0] : list.getSelectedItemPosition();
                        if (position >= 0 && position < sources.size()) {
                            list.performItemClick(list.getChildAt(position - list.getFirstVisiblePosition()), position, position);
                        }
                    }
                    return true;
                }
                return false;
            });
            probesStarted[0] = true;
            probes.start(sources, measured);
        });
        return dialog;
    }
    private static void revealSelection(Activity activity, ListView list, int[] cursor, int target, int count) {
        if (list == null || target < 0 || target >= count) return;
        cursor[0] = target;
        int padTop = list.getPaddingTop();
        int padBottom = list.getPaddingBottom();
        int visibleTop = list.getClipToPadding() ? padTop : 0;
        int visibleBottom = list.getClipToPadding() ? list.getHeight() - padBottom : list.getHeight();
        int restBottom = list.getHeight() - padBottom;
        if (visibleBottom <= visibleTop) {
            list.setSelection(target);
            PlayerDrawer.highlight(list, target);
            return;
        }
        int first = list.getFirstVisiblePosition();
        int childIndex = target - first;
        View targetView = childIndex >= 0 && childIndex < list.getChildCount() ? list.getChildAt(childIndex) : null;
        if (targetView != null) {
            if (targetView.getTop() < visibleTop) {
                list.setSelectionFromTop(target, 0);
            } else if (targetView.getBottom() > visibleBottom) {
                list.setSelectionFromTop(target, Math.max(0, restBottom - targetView.getHeight() - padTop));
            } else {
                list.setSelectionFromTop(target, targetView.getTop() - padTop);
            }
        } else if (target < first) {
            list.setSelectionFromTop(target, 0);
        } else {
            int estimated = list.getChildCount() > 0 ? list.getChildAt(list.getChildCount() - 1).getHeight() : Ui.dp(activity, 68);
            list.setSelectionFromTop(target, Math.max(0, restBottom - estimated - padTop));
            list.post(() -> {
                if (cursor[0] != target) return;
                int pTop = list.getPaddingTop(), pBottom = list.getPaddingBottom();
                int vTop = list.getClipToPadding() ? pTop : 0;
                int vBottom = list.getClipToPadding() ? list.getHeight() - pBottom : list.getHeight();
                if (vBottom <= vTop) return;
                int idx = target - list.getFirstVisiblePosition();
                View realized = idx >= 0 && idx < list.getChildCount() ? list.getChildAt(idx) : null;
                if (realized != null && realized.getHeight() != estimated) {
                    list.setSelectionFromTop(target, Math.max(0, list.getHeight() - pBottom - realized.getHeight() - pTop));
                    PlayerDrawer.highlight(list, target);
                }
            });
        }
        PlayerDrawer.highlight(list, target);
    }
    private static final class SourceRow extends PlayerDrawer.Option {
        final TextView caption,latency,resolution;
        SourceRow(Activity activity) {
            super(activity);caption=title;latency=detail;
            removeView(latency);
            android.widget.LinearLayout metadata=new android.widget.LinearLayout(activity);
            metadata.setGravity(android.view.Gravity.CENTER_VERTICAL);
            resolution=Ui.text(activity,"",11,Ui.TEXT);resolution.setTag("source-resolution");
            metadata.addView(resolution,new android.widget.LinearLayout.LayoutParams(0,-2,1));
            metadata.addView(latency,new android.widget.LinearLayout.LayoutParams(-2,-2));
            android.widget.LinearLayout.LayoutParams mp=new android.widget.LinearLayout.LayoutParams(-1,-2);mp.topMargin=Ui.dp(activity,8);addView(metadata,mp);
            caption.setTextSize(13);setMinimumHeight(Ui.dp(activity,68));badge.setText("使用中");
        }
        void updateLatency(SourceLatency.Result result, boolean current) {
            int color = result.success() ? result.millis <= 800 ? 0xff79d9a1 : result.millis <= 2000 ? 0xffe7c66d : 0xfff19575
                    : result.label.equals("等待测速") || result.label.equals("测速中…") ? Ui.MUTED : 0xfff19575;
            latency.setText(result.success()?"响应  "+result.label:result.label);latency.setTextColor(color);
            setContentDescription(caption.getText() + "，" + resolution.getText() + "，" + result.label+(current?"，当前使用":""));
        }
    }
}
