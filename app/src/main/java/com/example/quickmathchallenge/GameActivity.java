package com.example.quickmathchallenge;

import android.content.Intent;
import android.database.SQLException;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.method.DigitsKeyListener;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RatingBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;
import java.util.Random;
import java.util.concurrent.TimeUnit;

public class GameActivity extends AppCompatActivity {
    // Matches the Spinner order documented in MainActivity and operator_entries.
    private static final int OPERATOR_ADD = 0;
    private static final int OPERATOR_SUBTRACT = 1;
    private static final int OPERATOR_MULTIPLY = 2;
    // Decimal input syntax, independent of the display language.
    private static final int DECIMAL_RADIX = 10;
    private static final char MINUS_SIGN = '-';
    private static final long MILLIS_PER_SECOND = TimeUnit.SECONDS.toMillis(1);

    // Bundle keys are internal identifiers, not localized UI text.
    private static final String STATE_A = "a";
    private static final String STATE_B = "b";
    private static final String STATE_SCORE = "score";
    private static final String STATE_REMAINING = "remaining";
    private static final String STATE_ENDED = "ended";
    private static final String STATE_CONFIRMING = "confirming";
    private static final String STATE_ANSWER = "answer";
    private static final String STATE_RATING = "rating";
    private static final String STATE_MUSIC_POSITION = "musicPosition";

    private final Random random = new Random();
    private String name, operatorSymbol;
    private int maxNumber, minNumber, operator, a, b, score, pointsPerCorrectAnswer;
    private long roundDuration, timerTick, remaining, deadline;
    private boolean musicOn, ended, confirming, resumed;
    private int musicPosition;
    private CountDownTimer timer;
    private MediaPlayer player;
    private AlertDialog exitDialog;
    private TextView tvTimer, tvScore, tvQuestion, tvFinalScore;
    private EditText etAnswer;
    private Button btnSubmit, btnSaveScore;
    private RatingBar ratingBar;
    private View cardSummary, cardQuestionStage;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_game);
        bindViews();
        configureAnswerInput();
        loadGameRules();
        if (!readGameSettings()) {
            Toast.makeText(this, R.string.toast_invalid_game_settings, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (state == null) {
            remaining = roundDuration;
            nextQuestion();
        } else {
            restoreGameState(state);
        }

        // The existing XML defines the rating scale, initial value and step size.
        ratingBar.setContentDescription(getString(R.string.label_rating));
        ratingBar.setOnRatingBarChangeListener((bar, rating, fromUser) -> {
            if (rating < bar.getStepSize()) bar.setRating(bar.getStepSize());
        });
        if (ratingBar.getRating() < ratingBar.getStepSize()) {
            ratingBar.setRating(ratingBar.getStepSize());
        }
        btnSubmit.setOnClickListener(v -> submitAnswer());
        btnSaveScore.setOnClickListener(v -> saveScore());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { showExitDialog(); }
        });
        render();
    }

    private void bindViews() {
        tvTimer = findViewById(R.id.tvTimer);
        tvScore = findViewById(R.id.tvScore);
        tvQuestion = findViewById(R.id.tvQuestion);
        tvFinalScore = findViewById(R.id.tvFinalScore);
        etAnswer = findViewById(R.id.etAnswer);
        btnSubmit = findViewById(R.id.btnSubmit);
        btnSaveScore = findViewById(R.id.btnSaveScore);
        ratingBar = findViewById(R.id.ratingBar);
        cardSummary = findViewById(R.id.cardSummary);
        cardQuestionStage = findViewById(R.id.cardQuestionStage);
    }

    @SuppressWarnings("deprecation") // Legacy overload for API 24–25.
    private void configureAnswerInput() {
        // Keep numberSigned from the existing XML and normalize digits from any
        // supported Unicode decimal script before Android's numeric filter runs.
        int inputType = etAnswer.getInputType();
        InputFilter[] existingFilters = etAnswer.getFilters();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            etAnswer.setKeyListener(DigitsKeyListener.getInstance(Locale.US, true, false));
        } else {
            etAnswer.setKeyListener(DigitsKeyListener.getInstance(true, false));
        }
        etAnswer.setRawInputType(inputType);
        InputFilter[] filters = new InputFilter[existingFilters.length + 1];
        filters[0] = (source, start, end, dest, dstart, dend) -> normalizeDigits(source, start, end);
        System.arraycopy(existingFilters, 0, filters, 1, existingFilters.length);
        etAnswer.setFilters(filters);

        // A hardware digit key may produce a different character in a Thai
        // keyboard layout. Prefer the actual numeric key code when available.
        etAnswer.setOnKeyListener((view, keyCode, event) -> {
            if (!canEditAnswer() || !event.hasNoModifiers()) return false;
            int digit = digitFromKeyCode(keyCode);
            boolean minus = keyCode == KeyEvent.KEYCODE_MINUS
                    || keyCode == KeyEvent.KEYCODE_NUMPAD_SUBTRACT;
            if (digit < 0 && !minus) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (minus) {
                    if (event.getRepeatCount() == 0) toggleAnswerSign();
                } else insertAnswerText(Character.toString(Character.forDigit(digit, DECIMAL_RADIX)));
            }
            // Consume both down and up so the translated character is not inserted again.
            return true;
        });
    }

    // Return null if the input is unchanged, as required by InputFilter.
    private static CharSequence normalizeDigits(CharSequence source, int start, int end) {
        SpannableStringBuilder normalized = null;
        for (int index = start; index < end; index++) {
            char original = source.charAt(index);
            int digit = Character.digit(original, DECIMAL_RADIX);
            char replacement = digit >= 0 ? Character.forDigit(digit, DECIMAL_RADIX) : original;
            if (original == '\u2212') replacement = MINUS_SIGN;
            if (replacement != original) {
                if (normalized == null) normalized = new SpannableStringBuilder(source, start, end);
                int offset = index - start;
                normalized.replace(offset, offset + 1, Character.toString(replacement));
            }
        }
        return normalized;
    }

    private static int digitFromKeyCode(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return keyCode - KeyEvent.KEYCODE_0;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
            return keyCode - KeyEvent.KEYCODE_NUMPAD_0;
        }
        return -1;
    }

    private boolean canEditAnswer() {
        return !ended && !confirming && etAnswer.isEnabled();
    }

    private void insertAnswerText(CharSequence text) {
        if (!canEditAnswer()) return;
        Editable answer = etAnswer.getText();
        int start = etAnswer.getSelectionStart();
        int end = etAnswer.getSelectionEnd();
        if (start < 0 || end < 0) start = end = answer.length();
        int left = Math.min(start, end);
        int right = Math.max(start, end);
        int oldLength = answer.length();
        answer.replace(left, right, text);
        int insertedLength = answer.length() - oldLength + right - left;
        etAnswer.setSelection(left + Math.max(0, insertedLength));
    }

    private void toggleAnswerSign() {
        if (!canEditAnswer()) return;
        Editable answer = etAnswer.getText();
        if (answer.length() > 0 && answer.charAt(0) == MINUS_SIGN) {
            answer.delete(0, 1);
        } else if (answer.length() > 0 && answer.charAt(0) == '+') {
            answer.replace(0, 1, Character.toString(MINUS_SIGN));
        } else {
            answer.insert(0, Character.toString(MINUS_SIGN));
        }
        etAnswer.setSelection(answer.length());
    }

    private void loadGameRules() {
        roundDuration = TimeUnit.SECONDS.toMillis(getResources().getInteger(R.integer.game_duration_seconds));
        timerTick = getResources().getInteger(R.integer.game_timer_tick_ms);
        pointsPerCorrectAnswer = getResources().getInteger(R.integer.game_points_per_correct_answer);
        minNumber = getResources().getInteger(R.integer.game_min_operand);
    }

    private boolean readGameSettings() {
        Intent intent = getIntent();
        name = intent.getStringExtra(MainActivity.EXTRA_NAME);
        if (name == null || name.trim().isEmpty()) name = getString(R.string.default_player_name);
        // MainActivity is the source of the difficulty range. Do not repeat 10/20/50 here.
        maxNumber = intent.getIntExtra(MainActivity.EXTRA_MAX_NUMBER, 0);
        operator = intent.getIntExtra(MainActivity.EXTRA_OPERATOR, AdapterView.INVALID_POSITION);
        if (!intent.hasExtra(MainActivity.EXTRA_MUSIC_ON)) return false;
        musicOn = intent.getBooleanExtra(MainActivity.EXTRA_MUSIC_ON, false);

        String[] entries = getResources().getStringArray(R.array.operator_entries);
        if (maxNumber < minNumber || operator < 0 || operator >= entries.length
                || roundDuration <= 0 || timerTick <= 0 || pointsPerCorrectAnswer <= 0
                || minNumber <= 0) return false;
        if (operator != OPERATOR_ADD && operator != OPERATOR_SUBTRACT
                && operator != OPERATOR_MULTIPLY) return false;

        // Both existing localized arrays use "symbol + whitespace + label".
        // Read the symbol from that same array rather than duplicating the symbols.
        String entry = entries[operator].trim();
        if (entry.isEmpty()) return false;
        operatorSymbol = entry.split("\\s+", 2)[0];
        return true;
    }

    private void restoreGameState(Bundle state) {
        a = state.getInt(STATE_A);
        b = state.getInt(STATE_B);
        score = state.getInt(STATE_SCORE);
        remaining = state.getLong(STATE_REMAINING, roundDuration);
        ended = state.getBoolean(STATE_ENDED);
        confirming = state.getBoolean(STATE_CONFIRMING);
        musicPosition = state.getInt(STATE_MUSIC_POSITION);
        etAnswer.setText(state.getString(STATE_ANSWER, ""));
        ratingBar.setRating(state.getFloat(STATE_RATING, ratingBar.getRating()));
    }

    private int randomOperand() {
        return minNumber + random.nextInt(maxNumber - minNumber + 1);
    }

    private void nextQuestion() {
        a = randomOperand();
        b = randomOperand();
    }

    private int correctAnswer() {
        switch (operator) {
            case OPERATOR_ADD: return a + b;
            case OPERATOR_SUBTRACT: return a - b;
            case OPERATOR_MULTIPLY: return a * b;
            default: throw new IllegalStateException();
        }
    }

    private void renderTimer() {
        // Round upward so the HUD does not show zero while time still remains.
        long seconds = TimeUnit.MILLISECONDS.toSeconds(remaining);
        if (remaining % MILLIS_PER_SECOND != 0) seconds++;
        tvTimer.setText(getString(R.string.timer_format, seconds));
    }

    private void render() {
        renderTimer();
        tvScore.setText(getString(R.string.score_format, score));
        tvQuestion.setText(getString(R.string.question_format, a, operatorSymbol, b));
        cardQuestionStage.setVisibility(ended ? View.GONE : View.VISIBLE);
        cardSummary.setVisibility(ended ? View.VISIBLE : View.GONE);
        btnSubmit.setEnabled(!ended && !confirming);
        etAnswer.setEnabled(!ended && !confirming);
        btnSaveScore.setEnabled(ended && !confirming);
        tvFinalScore.setText(getString(R.string.final_score_format, score));
    }

    private void submitAnswer() {
        if (ended || confirming || timer == null) return;
        if (SystemClock.elapsedRealtime() >= deadline) {
            endGame();
            return;
        }
        String input = etAnswer.getText().toString().trim();
        if (input.isEmpty()) {
            Toast.makeText(this, R.string.toast_empty_answer, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            if (Integer.parseInt(input) == correctAnswer()) {
                score += pointsPerCorrectAnswer;
                nextQuestion();
                etAnswer.setText("");
                render();
                return;
            }
        } catch (NumberFormatException ignored) { }
        Toast.makeText(this, R.string.toast_wrong_answer, Toast.LENGTH_SHORT).show();
        etAnswer.selectAll();
    }

    private long currentRemaining() {
        return timer == null ? remaining : Math.max(0, deadline - SystemClock.elapsedRealtime());
    }

    private void startRound() {
        if (!resumed || isFinishing() || ended || confirming || timer != null) return;
        if (remaining <= 0) {
            endGame();
            return;
        }
        deadline = SystemClock.elapsedRealtime() + remaining;
        timer = new CountDownTimer(remaining, timerTick) {
            @Override public void onTick(long millis) {
                remaining = currentRemaining();
                renderTimer();
            }
            @Override public void onFinish() { endGame(); }
        };
        timer.start();
        if (!ended) startMusic();
    }

    private void startMusic() {
        if (!musicOn) return;
        try {
            if (player == null) {
                player = MediaPlayer.create(this, R.raw.bg_music);
                if (player == null) return;
                player.setOnErrorListener((mp, what, extra) -> {
                    if (player == mp) releaseMusic();
                    return true;
                });
                player.setLooping(true);
                if (musicPosition > 0) player.seekTo(musicPosition);
            }
            player.start();
        } catch (IllegalStateException e) {
            releaseMusic();
        }
    }

    private void pauseRound() {
        if (timer != null) {
            remaining = currentRemaining();
            timer.cancel();
            timer = null;
        }
        if (player != null) {
            try {
                if (player.isPlaying()) player.pause();
                musicPosition = player.getCurrentPosition();
            } catch (IllegalStateException e) {
                releaseMusic();
            }
        }
    }

    private void releaseMusic() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void endGame() {
        if (ended) return;
        pauseRound();
        remaining = 0;
        ended = true;
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(etAnswer.getWindowToken(), 0);
        etAnswer.clearFocus();
        render();
        cardSummary.announceForAccessibility(getString(R.string.dialog_time_up_title));
    }

    private void showExitDialog() {
        if (exitDialog != null && exitDialog.isShowing()) return;
        pauseRound();
        if (!ended && remaining == 0) endGame();
        confirming = true;
        render();
        exitDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_exit_title)
                .setMessage(ended ? R.string.dialog_exit_summary_message : R.string.dialog_exit_message)
                .setPositiveButton(R.string.btn_exit, (dialog, which) -> finish())
                .setNegativeButton(ended ? R.string.btn_cancel : R.string.btn_resume,
                        (dialog, which) -> resumeAfterDialog())
                .setOnCancelListener(dialog -> resumeAfterDialog())
                .create();
        exitDialog.show();
    }

    private void resumeAfterDialog() {
        confirming = false;
        render();
        startRound();
    }

    // Save the completed round directly to the member 5 SQLite database.
    private void saveScore() {
        if (!ended || confirming || !btnSaveScore.isEnabled()) return;
        btnSaveScore.setEnabled(false);
        int stars = Math.round(Math.max(ratingBar.getStepSize(), ratingBar.getRating()));
        try {
            DatabaseHelper.getInstance(this).addScore(name, score, stars);
            Toast.makeText(this, R.string.toast_score_saved, Toast.LENGTH_SHORT).show();
            finish();
        } catch (SQLException | IllegalArgumentException | IllegalStateException e) {
            btnSaveScore.setEnabled(true);
            Toast.makeText(this, R.string.toast_score_failed, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        resumed = true;
        if (confirming) showExitDialog();
        else startRound();
    }

    @Override protected void onPause() {
        resumed = false;
        pauseRound();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putLong(STATE_REMAINING, currentRemaining());
        out.putInt(STATE_A, a);
        out.putInt(STATE_B, b);
        out.putInt(STATE_SCORE, score);
        out.putBoolean(STATE_ENDED, ended);
        out.putBoolean(STATE_CONFIRMING, confirming);
        out.putString(STATE_ANSWER, etAnswer.getText().toString());
        out.putFloat(STATE_RATING, ratingBar.getRating());
        int position = musicPosition;
        if (player != null) {
            try { position = player.getCurrentPosition(); }
            catch (IllegalStateException ignored) { }
        }
        out.putInt(STATE_MUSIC_POSITION, position);
    }

    @Override protected void onDestroy() {
        resumed = false;
        pauseRound();
        if (exitDialog != null) exitDialog.dismiss();
        releaseMusic();
        super.onDestroy();
    }
}
