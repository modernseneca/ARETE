package org.arete.discipline;

import android.Manifest;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** One foreground call. Voice and keyboard feed the same turn, proposal and confirmation flow. */
final class AuraCall implements AuraMicrophone.Listener, AuraReschedule.Listener {
    static final int PERMISSION = 314;
    private final EveningReviewActivity owner;
    private final CalendarStore store;
    private final LifeConnections connections;
    private final EveningReview review;
    private final EveningOrbView orb;
    private final TextView status, caption;
    private final Button talk, primary, secondary;
    private final ImageButton type, end;
    private final LinearLayout choices;
    private final AuraMicrophone mic;
    private final AuraReschedule changes;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private Future<?> query;
    private Runnable afterPermission;
    private int generation;
    private ReviewPalette palette;
    private Dialog input;
    private String script = "";
    private boolean handsFreeEnabled, startupPermission, speechPermission, foreground, playing;

    AuraCall(EveningReviewActivity owner, CalendarStore store, LifeConnections connections,
             EveningReview review, EveningOrbView orb, TextView status, LinearLayout panel) {
        this.owner = owner;
        this.store = store;
        this.connections = connections;
        this.review = review;
        this.orb = orb;
        this.status = status;
        mic = new AuraMicrophone(owner, this);
        changes = new AuraReschedule(owner, store, connections, this);
        handsFreeEnabled = mic.onDevice() && handsFreePreference();
        status.setTextSize(14);
        status.setMaxLines(3);
        caption = new TextView(owner);
        caption.setGravity(Gravity.CENTER);
        caption.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        caption.setTextSize(17);
        caption.setLetterSpacing(-.025f);
        caption.setLineSpacing(dp(2), 1f);
        caption.setMaxLines(3);
        caption.setEllipsize(TextUtils.TruncateAt.END);
        caption.setOnClickListener(v -> {
            String text = caption.getText().toString();
            if (text.isEmpty()) return;
            interrupt();
            owner.showOverlay("Aura", text, "Close", null);
        });
        owner.add(panel, caption, 7);
        choices = new LinearLayout(owner);
        choices.setGravity(Gravity.CENTER);
        choices.setOrientation(LinearLayout.VERTICAL);
        primary = owner.action("", true, () -> {});
        secondary = owner.action("", false, () -> {});
        owner.add(choices, primary, 0);
        owner.add(choices, secondary, 5);
        owner.add(panel, choices, 12);
        choices.setVisibility(View.GONE);
        talk = owner.action("Talk", true, this::talk);
        talk.setMinWidth(dp(114));
        talk.setPadding(dp(14), dp(7), dp(14), dp(7));
        type = tool("Type a message", this::type);
        end = tool("End call with Aura", owner::finish);
        orb.setOnClickListener(v -> {
            if (playing || review.active()) {
                interrupt();
                onStatus(review.canResume() ? "Paused · Tap the ring to resume" : "Paused · Tap the ring to replay");
            } else {
                interrupt();
                owner.resumeBriefing();
            }
        });
    }

    private ImageButton tool(String label, Runnable run) {
        ImageButton button = new ImageButton(owner);
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setPadding(dp(12),dp(12),dp(12),dp(12));
        button.setOnClickListener(v -> run.run());
        return button;
    }

    void addControls(LinearLayout parent) {
        LinearLayout row = new LinearLayout(owner);
        row.setGravity(Gravity.CENTER);
        // Keep the keyboard and hang-up buttons circular. Only the central label grows.
        row.addView(type, new LinearLayout.LayoutParams(dp(50), dp(50)));
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(-2, -2);
        middle.setMargins(dp(10), 0, dp(10), 0);
        talk.setMinHeight(dp(50));
        talk.setMaxWidth(dp(Math.max(96,owner.getResources().getConfiguration().screenWidthDp - 164)));
        row.addView(talk, middle);
        row.addView(end, new LinearLayout.LayoutParams(dp(50), dp(50)));
        owner.add(parent, row, 6);
    }

    boolean supportsHandsFree() { return mic.onDevice(); }
    boolean handsFree() { return handsFreeEnabled; }

    private int dp(int value) { return Visuals.dp(owner, value); }

    void apply(ReviewPalette palette) {
        this.palette = palette;
        caption.setTextColor(palette.ink);
        owner.styleAction(primary, true);
        owner.styleAction(secondary, false);
        owner.styleAction(talk, true);
        talk.setCompoundDrawablesRelativeWithIntrinsicBounds(new Visuals.Icon(owner, "mic", palette.onPrimary, 18), null, null, null);
        talk.setCompoundDrawablePadding(dp(6));
        type.setImageResource(R.drawable.aura_keyboard);
        type.setColorFilter(palette.ink);
        type.setBackground(owner.pill(palette.glass, palette.edge));
        end.setImageResource(R.drawable.aura_hang_up);
        end.setBackground(owner.pill(0xffbd3f55, Color.TRANSPARENT));
        controls();
    }

    private void controls() {
        boolean listening = mic.active() && !mic.monitoring();
        talk.setText(listening ? "Mute" : playing ? "Interrupt" : "Talk");
        talk.setContentDescription(listening ? "Stop listening" : playing ? "Interrupt and speak" : "Talk to Aura");
        orb.setListening(listening);
    }

    boolean start() {
        foreground = true;
        if (!handsFreeEnabled || mic.granted()) return true;
        startupPermission = true;
        requestMicrophone();
        return false;
    }

    void foreground() {
        foreground = true;
        windowReady();
    }

    // A microphone dialog may deliver its result before Android resumes the activity.
    void windowReady() {
        if (afterPermission == null || !foreground || !owner.hasWindowFocus() || owner.isFinishing()) return;
        Runnable action = afterPermission;
        afterPermission = null;
        action.run();
    }

    private void requestMicrophone() {
        owner.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, PERMISSION);
    }

    private boolean handsFreePreference() {
        return owner.getSharedPreferences("arete_review_voice", 0).getBoolean("auraHandsFree", true);
    }

    private void saveHandsFree(boolean enabled) {
        handsFreeEnabled = enabled;
        owner.getSharedPreferences("arete_review_voice", 0).edit().putBoolean("auraHandsFree", enabled).apply();
    }

    void permissionResult() {
        boolean granted = mic.granted();
        boolean resume = startupPermission;
        startupPermission = false;
        boolean speak = speechPermission;
        speechPermission = false;
        if (!granted) saveHandsFree(false);
        else if (!speak) saveHandsFree(mic.onDevice());
        controls();
        if (resume) afterPermission = owner::prepareReview;
        else if (!granted) onStatus("Microphone off · Type instead");
        else if (speak) afterPermission = () -> mic.listen("", true);
        else afterPermission = this::listenAutomatically;
        windowReady();
    }

    void toggleHandsFree() {
        if (!handsFreeEnabled && !mic.granted()) {
            requestMicrophone();
            return;
        }
        saveHandsFree(!handsFreeEnabled);
        if (handsFreeEnabled) listenAutomatically();
        else {
            mic.cancel();
            onStatus(playing ? "Speaking" : "Microphone off");
        }
        controls();
    }

    String briefing(DailyReviewData day) {
        interrupt();
        changes.discard();
        choices.setVisibility(View.GONE);
        script = day.summary();
        caption.setTextSize(17);
        caption.setMaxLines(3);
        LivingPlan plan = new LivingPlan(owner, store, connections, ZonedDateTime.now());
        CalendarStore.Entry focus = store.find(owner.getIntent().getStringExtra("arete.focus"));
        if (focus == null || focus.done || focus.date.isAfter(day.date)) focus = plan.focus;
        changes.focus(focus, false);
        if (focus != null) {
            caption.setText(focus.title);
            String title = Store.clip(focus.title.replaceAll("[\\p{Cntrl}\\s]+", " "), 80);
            String greeting = day.period.greeting + "! ";
            if (script.startsWith(greeting)) {
                script = greeting + "Your focus is " + title + ". " + script.substring(greeting.length());
            }
        }
        else if (!plan.upcoming.isEmpty()) {
            LivingPlan.Item next = plan.upcoming.get(0);
            changes.focus(next.local, next.linked != null);
            caption.setText(next.title);
        } else caption.setText(plan.contextLine);
        return script;
    }

    void playback(EveningReview.Playback state) {
        playing = state.active();
        switch (state) {
            case SPEAKING -> {
                onStatus("Speaking");
                listenAutomatically();
            }
            case FINISHED -> {
                mic.cancel();
                onStatus("Ready when you are");
                listenAutomatically();
            }
            case IDLE -> {
                main.removeCallbacks(startAutomatic);
                if (!mic.active() || mic.monitoring()) mic.cancel();
                if (mic.active()) onStatus("Listening…");
            }
            case ERROR, UNAVAILABLE -> {
                main.removeCallbacks(startAutomatic);
                mic.cancel();
                onStatus("Voice unavailable");
            }
            default -> {}
        }
        controls();
    }

    private void listenAutomatically() {
        main.removeCallbacks(startAutomatic);
        if (foreground && handsFreeEnabled && mic.granted()) main.postDelayed(startAutomatic, 350);
    }

    private final Runnable startAutomatic = this::automaticTurn;
    private void automaticTurn() {
        if (foreground && handsFreeEnabled && !mic.active() && owner.hasWindowFocus() && input == null)
            mic.listen(playing ? script : "", false);
    }

    private void talk() {
        boolean listening = mic.active() && !mic.monitoring();
        interrupt();
        if (listening) {
            saveHandsFree(false);
            onStatus("Microphone off");
        } else if (!mic.granted()) {
            speechPermission = true;
            requestMicrophone();
        } else mic.listen("", true);
    }

    void interrupt() {
        ++generation;
        if (query != null) query.cancel(true);
        query = null;
        main.removeCallbacks(startAutomatic);
        changes.interrupt();
        mic.cancel();
        review.pauseBriefing();
        owner.stopPlayback();
        if (foreground) onStatus("Tap Talk to speak");
        else controls();
    }

    void background() {
        foreground = false;
        afterPermission = null;
        interrupt();
    }

    void close() {
        background();
        if (input != null) input.dismiss();
        network.shutdownNow();
    }

    @Override public void onStatus(String text) {
        status.setText(text);
        controls();
    }

    @Override public void onLevel(float rms) { orb.inputLevel(rms); }

    @Override public void onInterrupt() {
        review.pauseBriefing();
        owner.stopPlayback();
        onStatus("Listening…");
    }

    private void type() {
        if (input != null) return;
        interrupt();
        Dialog dialog = new Dialog(owner);
        input = dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout sheet = new LinearLayout(owner);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(19),dp(20),dp(19),dp(18));
        MistDialog mist = MistDialog.of(palette.dark());
        sheet.setBackground(owner.rounded(mist.surface, Color.TRANSPARENT, 26));
        EditText words = new EditText(owner);
        words.setHint(changes.awaitingTime() ? "Tomorrow at 3 PM" : "Move that to 3 PM");
        words.setContentDescription("Message Aura");
        words.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1600)});
        words.setTextColor(mist.ink);
        words.setHintTextColor(mist.muted);
        words.setSingleLine();
        words.setImeOptions(EditorInfo.IME_ACTION_SEND);
        words.setPadding(dp(12),dp(14),dp(12),dp(14));
        words.setBackground(owner.rounded(mist.soft, mist.edge, 15));
        owner.add(sheet, words, 0);
        Button send = owner.action("Send to Aura", true, () -> {
            String command = words.getText().toString().trim();
            if (command.isEmpty()) { words.setError("Enter a request"); return; }
            dialog.dismiss();
            onCommand(command);
        });
        words.setOnEditorActionListener((v, action, event) -> action == EditorInfo.IME_ACTION_SEND && send.performClick());
        Button cancel = owner.action("Cancel", false, dialog::dismiss);
        mist.style(send, true);
        mist.style(cancel, false);
        LinearLayout actions = new LinearLayout(owner);
        actions.addView(cancel, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams next = new LinearLayout.LayoutParams(0, -2, 1.55f);
        next.setMarginStart(dp(8));
        actions.addView(send, next);
        owner.add(sheet, actions, 14);
        dialog.setOnDismissListener(ignored -> input = null);
        if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        words.requestFocus();
        owner.showDialog(dialog, sheet, 420);
    }

    @Override public void onCommand(String text) {
        if (!foreground || owner.isFinishing()) return;
        interrupt();
        AuraCommand command = AuraCommand.parse(text, changes.awaitingTime());
        choices.setVisibility(View.GONE);
        caption.setMaxLines(3);
        switch (command.action()) {
            case WAIT -> {
                onStatus("Paused · Tap Talk to continue");
                if (changes.proposed()) proposalButtons();
                listenAutomatically();
            }
            case CANCEL -> {
                changes.discard();
                reply("Okay, I’ll leave your plan as it is.");
            }
            case REVIEW -> owner.replay();
            case RESUME -> owner.resumeBriefing();
            case NEXT -> next();
            case CLARIFY_TIME, MOVE -> {
                onStatus("Checking your calendar…");
                changes.propose(command);
            }
            case CONFIRM -> changes.confirm();
            case CHECK -> {
                if (changes.proposed()) {
                    proposalButtons();
                    onStatus("Say “Confirm move” or tap below");
                } else onStatus("Which time works for you?");
                listenAutomatically();
            }
            case DRAFT -> {
                changes.discard();
                caption.setText(command.words());
                onStatus("Check your request in the planner");
                options("Open planner", () -> handoff("arete.dictate", command.words()), "Cancel", this::cancel);
            }
            case HELP -> offerAI(command.words());
        }
    }

    private void next() {
        ZonedDateTime now = ZonedDateTime.now();
        LivingPlan plan = new LivingPlan(owner, store, connections, now);
        if (!plan.upcoming.isEmpty()) {
            LivingPlan.Item item = plan.upcoming.get(0);
            if (plan.focus == null || plan.focus.start == null || !plan.focus.date.equals(now.toLocalDate())
                    || plan.focus.start.isBefore(now.toLocalTime().withSecond(0).withNano(0)) || item.start.isBefore(plan.focus.start)) {
                changes.focus(item.local, item.linked != null);
                DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(owner) ? "HH:mm" : "h:mm a", Locale.getDefault());
                reply("Next up, " + item.title + " at " + clock.format(item.start) + ".");
                return;
            }
        }
        changes.focus(plan.focus, false);
        reply(plan.focus == null ? "You have no more timed items today." : plan.focus.title + ". " + plan.contextLine);
    }

    private void options(String first, Runnable action, String second, Runnable alternative) {
        primary.setText(first);
        primary.setOnClickListener(v -> { interrupt(); choices.setVisibility(View.GONE); action.run(); });
        secondary.setText(second);
        secondary.setOnClickListener(v -> { interrupt(); choices.setVisibility(View.GONE); alternative.run(); });
        choices.setVisibility(View.VISIBLE);
    }

    private void cancel() {
        changes.discard();
        reply("Okay, I’ll leave your plan as it is.");
    }

    private void proposalButtons() {
        // Keep the proposed time and any reminder visible even with a long task title.
        caption.setMaxLines(Integer.MAX_VALUE);
        options("Confirm move", changes::confirm, "Cancel", this::cancel);
    }

    @Override public void suggest(String message) {
        reply(message);
        proposalButtons();
    }

    @Override public void reply(String message) {
        script = message;
        caption.setMaxLines(3);
        caption.setText(message);
        caption.setTextSize(message.length() > 130 ? 15 : 17);
        owner.reply(message);
    }

    private void handoff(String key, String value) {
        // Only return a command to the planner that launched this private call activity.
        Intent route = new Intent();
        if (value == null) route.putExtra(key, true);
        else route.putExtra(key, value);
        owner.setResult(android.app.Activity.RESULT_OK, route);
        owner.finish();
    }

    private void offerAI(String text) {
        changes.discard();
        if (!CalendarAi.configured(owner)) {
            reply("Try “What’s next?” or “Move that to 3 PM”. Sign in for more planning advice.");
            return;
        }
        caption.setText(text);
        onStatus("Send this request to Aura online?");
        options("Ask Aura", () -> ask(text), "Cancel", this::cancel);
    }

    private void ask(String text) {
        int ticket = ++generation;
        onStatus("Thinking…");
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = LocalDate.now(zone);
        query = network.submit(() -> {
            try {
                CalendarAi.Result result = CalendarAi.planVoice(owner.getApplicationContext(), text, day, zone);
                main.post(() -> {
                    if (ticket != generation || !foreground) return;
                    query = null;
                    reply(result.answer);
                    boolean draft = result.draft != null;
                    options(draft ? "Review in planner" : "Back to briefing",
                        draft ? () -> handoff("arete.dictate", text) : owner::resumeBriefing,
                        "Report AI output", () -> handoff("arete.aura.report", null));
                });
            } catch (IOException | RuntimeException error) {
                main.post(() -> {
                    if (ticket != generation || !foreground) return;
                    query = null;
                onStatus("Couldn’t reach Aura");
                    options("Try again", () -> ask(text), "Cancel", this::cancel);
                });
            }
        });
    }
}
