package org.arete.discipline;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.Locale;
import java.util.function.Consumer;

/** The calendar editor's month grid, styled and presented by the ARETĒ sheet. */
final class PlanningDatePicker {
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);

    private final CalendarActivity host;
    private final Locale locale;
    private final DateTimeFormatter fullDate;
    private final DateTimeFormatter monthName;
    private final NumberFormat number;
    private final DayOfWeek firstDay;
    private final LocalDate today = LocalDate.now();
    private final TextView[] days = new TextView[42];
    private final LinearLayout content;
    private final TextView selection, monthTitle;
    private final ImageView previous, next;
    private final TextView yearButton;
    private final LinearLayout yearPanel;
    private final EditText yearInput;
    private LocalDate selected;
    private YearMonth month;

    PlanningDatePicker(CalendarActivity host, LocalDate current, Dialog dialog,
                       LinearLayout content, Consumer<LocalDate> onDate) {
        this.host = host;
        this.content = content;
        selected = current;
        month = YearMonth.from(current);
        locale = host.getResources().getConfiguration().getLocales().get(0);
        fullDate = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
        monthName = DateTimeFormatter.ofPattern("LLLL yyyy", locale);
        number = NumberFormat.getIntegerInstance(locale);
        number.setGroupingUsed(false);
        firstDay = WeekFields.of(locale).getFirstDayOfWeek();

        TextView heading = host.text("Choose a date", 23, host.ink(), BOLD);
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        host.add(content, heading, 2);

        LinearLayout summary = host.column();
        host.pad(summary, 14, 11, 14, 11);
        boolean night = host.dark();
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            night ? new int[] {0xff2b2b53, 0xff24364a} : new int[] {0xfff1eaff, 0xffeaf2fc, 0xffeef8fa});
        gradient.setCornerRadius(host.d(20));
        summary.setBackground(gradient);
        selection = host.text("", 17, host.ink(), BOLD);
        selection.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.add(summary, selection, 0);
        host.add(content, summary, 10);

        LinearLayout navigation = host.row();
        previous = host.iconControl("back", "Previous month", () -> showMonth(month.minusMonths(1)));
        next = host.iconControl("arrow", "Next month", () -> showMonth(month.plusMonths(1)));
        navigation.addView(previous, new LinearLayout.LayoutParams(host.d(46), host.d(46)));
        monthTitle = host.text("", 16, host.ink(), MEDIUM);
        monthTitle.setGravity(Gravity.CENTER);
        monthTitle.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        navigation.addView(monthTitle, new LinearLayout.LayoutParams(0, -2, 1));
        navigation.addView(next, new LinearLayout.LayoutParams(host.d(46), host.d(46)));
        host.add(content, navigation, 12);

        LinearLayout weekdays = host.row();
        boolean compact = host.getResources().getConfiguration().screenWidthDp < 350
            || host.getResources().getConfiguration().fontScale > 1.3f;
        for (int offset = 0; offset < 7; offset++) {
            DayOfWeek weekday = firstDay.plus(offset);
            TextView dayName = host.text(weekday.getDisplayName(compact ? TextStyle.NARROW : TextStyle.SHORT, locale),
                11, host.muted(), MEDIUM);
            dayName.setGravity(Gravity.CENTER);
            dayName.setMaxLines(1);
            dayName.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            weekdays.addView(dayName, new LinearLayout.LayoutParams(0, host.d(24), 1));
        }
        host.add(content, weekdays, 6);
        for (int week = 0; week < 6; week++) {
            LinearLayout row = host.row();
            for (int weekday = 0; weekday < 7; weekday++) {
                int offset = week * 7 + weekday;
                TextView view = host.text("", 14, host.ink(), MEDIUM);
                view.setGravity(Gravity.CENTER);
                view.setMinHeight(host.d(43));
                host.click(view, () -> choose(dateAt(offset)));
                row.addView(view, new LinearLayout.LayoutParams(0, -1, 1));
                days[offset] = view;
            }
            host.add(content, row, 0);
        }

        LinearLayout shortcuts = host.row();
        host.pair(shortcuts, host.button("Today", false, () -> choose(today)),
            yearButton = host.button("Jump to year", false, this::toggleYear));
        host.add(content, shortcuts, 8);

        yearPanel = host.row();
        yearInput = new EditText(host);
        yearInput.setSingleLine(true);
        yearInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        yearInput.setFilters(new InputFilter[] {new InputFilter.LengthFilter(4)});
        yearInput.setTextColor(host.ink());
        yearInput.setHintTextColor(host.muted());
        yearInput.setHint("Year");
        yearInput.setContentDescription("Year");
        host.pair(yearPanel, yearInput, host.button("Show year", false, this::applyYear));
        yearPanel.setVisibility(View.GONE);
        host.add(content, yearPanel, 6);

        LinearLayout actions = host.row();
        host.pair(actions, host.button("Cancel", false, dialog::dismiss),
            host.button("Use date", true, () -> {
                dialog.dismiss();
                onDate.accept(selected);
            }));
        host.add(content, actions, 10);

        render();
    }

    private void choose(LocalDate date) {
        selected = date;
        showMonth(YearMonth.from(date));
    }

    private void showMonth(YearMonth newMonth) {
        month = newMonth;
        render();
    }

    private LocalDate dateAt(int offset) {
        LocalDate first = month.atDay(1);
        int leading = Math.floorMod(first.getDayOfWeek().getValue() - firstDay.getValue(), 7);
        return first.plusDays(offset - leading);
    }

    private void render() {
        selection.setText(selected.format(fullDate));
        monthTitle.setText(month.format(monthName));
        previous.setEnabled(!month.equals(YearMonth.of(1, 1)));
        next.setEnabled(!month.equals(YearMonth.of(9999, 12)));
        for (int offset = 0; offset < days.length; offset++) {
            TextView view = days[offset];
            LocalDate candidate = dateAt(offset);
            boolean inMonth = candidate.getMonth() == month.getMonth();
            boolean picked = candidate.equals(selected);
            boolean currentDay = candidate.equals(today);
            view.setVisibility(inMonth ? View.VISIBLE : View.INVISIBLE);
            if (!inMonth) continue;
            view.setText(number.format(candidate.getDayOfMonth()));
            view.setContentDescription(candidate.format(fullDate) + (currentDay ? ", today" : ""));
            view.setSelected(picked);
            view.setTextColor(picked ? host.onPrimary() : host.ink());
            view.setBackground(host.touch(host.d(13), picked ? host.primary() : Color.TRANSPARENT,
                currentDay && !picked ? host.primary() : Color.TRANSPARENT));
        }
    }

    private void toggleYear() {
        boolean show = yearPanel.getVisibility() != View.VISIBLE;
        yearPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        yearButton.setText(show ? "Hide year" : "Jump to year");
        if (show) {
            yearInput.setText(Integer.toString(month.getYear()));
            yearInput.requestFocus();
            yearInput.selectAll();
        }
    }

    private void applyYear() {
        try {
            int year = Integer.parseInt(yearInput.getText().toString());
            if (year < 1 || year > 9999) throw new NumberFormatException();
            showMonth(month.withYear(year));
            toggleYear();
            yearButton.requestFocus();
            InputMethodManager keyboard = (InputMethodManager) host.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(content.getWindowToken(), 0);
        } catch (NumberFormatException invalid) {
            yearInput.setError("Enter a year from 1 to 9999");
        }
    }
}
