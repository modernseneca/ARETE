package org.arete.discipline;

import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalTime;
import java.util.Locale;
import java.util.function.Consumer;

/** Minute-precision time entry shared by the planner and daily reminder. */
final class TimePickerSheet {
    static void show(CalendarActivity host, String title, LocalTime current, String clearLabel,
                     Consumer<LocalTime> onTime) {
        LocalTime start = current == null ? LocalTime.of(9, 0) : current;
        boolean fullDay = DateFormat.is24HourFormat(host);
        LinearLayout body = host.column();
        Dialog dialog = host.sheet(body);
        dialog.setTitle(title);
        TextView heading = host.text(title, 23, host.ink(), Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        host.add(body, heading, 2);

        LinearLayout time = host.row();
        time.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        int displayHour = fullDay ? start.getHour() : (start.getHour() + 11) % 12 + 1;
        EditText hour = field(host, time, "Hour", displayHour, EditorInfo.IME_ACTION_NEXT);
        TextView colon = host.text(":", 32, host.muted(), Typeface.DEFAULT);
        colon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.pad(colon, 7, 0, 7, 20);
        time.addView(colon);
        EditText minute = field(host, time, "Minute", start.getMinute(), EditorInfo.IME_ACTION_DONE);
        hour.setNextFocusForwardId(minute.getId());
        host.add(body, time, 18);

        TextView pm = host.button("PM", false, () -> {});
        if (!fullDay) {
            LinearLayout period = host.column();
            TextView am = host.button("AM", false, () -> {});
            host.click(am, () -> select(host, am, pm));
            host.click(pm, () -> select(host, pm, am));
            host.add(period, am, 0);
            host.add(period, pm, 5);
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -2, .8f);
            slot.leftMargin = host.d(10);
            time.addView(period, slot);
            if (start.getHour() < 12) select(host, am, pm);
            else select(host, pm, am);
        }

        Runnable save = () -> {
            int h = read(hour, fullDay ? 0 : 1, fullDay ? 23 : 12);
            if (h < 0) return;
            int m = read(minute, 0, 59);
            if (m < 0) return;
            dialog.dismiss();
            onTime.accept(LocalTime.of(fullDay ? h : h % 12 + (pm.isSelected() ? 12 : 0), m));
        };
        minute.setOnEditorActionListener((field, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            save.run();
            return true;
        });
        LinearLayout actions = host.row();
        host.pair(actions, host.button("Cancel", false, dialog::dismiss), host.button("Save", true, save));
        host.add(body, actions, 20);
        if (clearLabel != null) {
            TextView clear = host.button(clearLabel, false, () -> {
                dialog.dismiss();
                onTime.accept(null);
            });
            clear.setBackground(host.touch(host.d(16), Color.TRANSPARENT, Color.TRANSPARENT));
            clear.setTextColor(host.primary());
            host.add(body, clear, 4);
        }
        host.showSheet(dialog, body);
    }

    private static EditText field(CalendarActivity host, LinearLayout row, String name, int value, int ime) {
        LinearLayout column = host.column();
        EditText input = new EditText(host);
        input.setId(View.generateViewId());
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(ime);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2)});
        input.setSelectAllOnFocus(true);
        input.setText(String.format(Locale.ROOT, "%02d", value));
        input.setTextColor(host.ink());
        input.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        input.setFontFeatureSettings("tnum");
        input.setTextSize(39);
        input.setGravity(Gravity.CENTER);
        input.setMinHeight(host.d(76));
        input.setBackground(host.touch(host.d(19), host.soft(), Color.TRANSPARENT));
        input.setOnFocusChangeListener((view, active) -> view.setBackground(
            host.touch(host.d(19), host.soft(), active ? host.primary() : Color.TRANSPARENT)));
        host.pad(input, 0, 4, 0, 4);
        host.add(column, input, 0);
        TextView label = host.text(name, 13, host.muted(), Typeface.DEFAULT);
        label.setLabelFor(input.getId());
        label.setGravity(Gravity.CENTER);
        host.add(column, label, 5);
        row.addView(column, new LinearLayout.LayoutParams(0, -2, 1));
        return input;
    }

    private static void select(CalendarActivity host, TextView selected, TextView other) {
        selected.setSelected(true);
        selected.setTextColor(host.onPrimary());
        selected.setBackground(host.touch(host.d(16), host.primary(), Color.TRANSPARENT));
        other.setSelected(false);
        other.setTextColor(host.ink());
        other.setBackground(host.touch(host.d(16), host.soft(), Color.TRANSPARENT));
    }

    private static int read(EditText input, int min, int max) {
        String text = input.getText().toString();
        int value = text.isEmpty() ? -1 : Integer.parseInt(text);
        if (value >= min && value <= max) return value;
        input.requestFocus();
        input.selectAll();
        input.setError("Enter a number from " + min + " to " + max);
        return -1;
    }
}
