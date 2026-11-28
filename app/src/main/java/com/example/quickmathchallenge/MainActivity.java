package com.example.quickmathchallenge;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.view.KeyEvent;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

public class MainActivity extends AppCompatActivity {

    // Intent keys: คนที่ 4 (GameActivity) ต้องใช้ชื่อชุดนี้ในการอ่านค่า
    public static final String EXTRA_NAME = "EXTRA_NAME";               // String
    public static final String EXTRA_MAX_NUMBER = "EXTRA_MAX_NUMBER";   // int: 10 / 20 / 50
    public static final String EXTRA_OPERATOR = "EXTRA_OPERATOR";       // int: 0 = +, 1 = -, 2 = ×
    public static final String EXTRA_MUSIC_ON = "EXTRA_MUSIC_ON";       // boolean

    // SharedPreferences
    private static final String PREFS_NAME = "QuickMathPrefs";
    private static final String KEY_PLAYER_NAME = "player_name";
    private static final String KEY_NIGHT_MODE = "night_mode";
    private static final String KEY_MUSIC_ON = "music_on";

    private EditText etPlayerName;
    private RadioGroup rgDifficulty;
    private Spinner spnOperator;
    private CompoundButton swMusic;
    private CompoundButton swTheme;
    private Button btnStartGame;
    private Button btnHighScore;

    private SharedPreferences prefs;

    private boolean backPressedOnce = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);

        // ตั้งโหมดกลางวัน/กลางคืนก่อน super.onCreate เพื่อไม่ให้หน้าจอกะพริบ
        applyNightMode(prefs.getBoolean(KEY_NIGHT_MODE, false));

        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        initViews();
        setupPlayerNameInput();
        setupSpinner();
        loadSavedSettings();   // ต้องทำก่อน setupListeners
        setupListeners();
        setupBackPress();
    }

    private void initViews() {
        etPlayerName = findViewById(R.id.etPlayerName);
        rgDifficulty = findViewById(R.id.rgDifficulty);
        spnOperator = findViewById(R.id.spnOperator);
        swMusic = findViewById(R.id.swMusic);
        swTheme = findViewById(R.id.swTheme);
        btnStartGame = findViewById(R.id.btnStartGame);
        btnHighScore = findViewById(R.id.btnHighScore);
    }

    // Keep the name field as free text. Only unmodified hardware digit keys
    // use their numeric key code instead of a locale-dependent character.
    private void setupPlayerNameInput() {
        etPlayerName.setOnKeyListener((view, keyCode, event) -> {
            if (!etPlayerName.isEnabled() || !event.hasNoModifiers()) return false;

            int digit = digitFromKeyCode(keyCode);
            if (digit < 0) return false;

            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                Editable name = etPlayerName.getText();
                int start = etPlayerName.getSelectionStart();
                int end = etPlayerName.getSelectionEnd();
                if (start < 0 || end < 0) start = end = name.length();
                int left = Math.min(start, end);
                int right = Math.max(start, end);
                int oldLength = name.length();
                name.replace(left, right, Integer.toString(digit));
                int insertedLength = name.length() - oldLength + right - left;
                etPlayerName.setSelection(left + Math.max(0, insertedLength));
            }
            // Consume the corresponding key-up as well, avoiding duplicate input.
            return event.getAction() == KeyEvent.ACTION_DOWN
                    || event.getAction() == KeyEvent.ACTION_UP;
        });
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

    private void setupSpinner() {
        // ลำดับ index: 0 = บวก, 1 = ลบ, 2 = คูณ
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(
                this, R.array.operator_entries, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spnOperator.setAdapter(adapter);
    }

    private void loadSavedSettings() {
        etPlayerName.setText(prefs.getString(KEY_PLAYER_NAME, ""));
        swMusic.setChecked(prefs.getBoolean(KEY_MUSIC_ON, true));
        swTheme.setChecked(prefs.getBoolean(KEY_NIGHT_MODE, false));
    }

    private void setupListeners() {
        // สลับธีมทันที
        swTheme.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean(KEY_NIGHT_MODE, isChecked).apply();
            applyNightMode(isChecked);
        });

        swMusic.setOnCheckedChangeListener((buttonView, isChecked) ->
                prefs.edit().putBoolean(KEY_MUSIC_ON, isChecked).apply());

        btnStartGame.setOnClickListener(v -> startGame());

        btnHighScore.setOnClickListener(v ->
                startActivity(new Intent(MainActivity.this, HighScoreActivity.class)));
    }

    private void applyNightMode(boolean night) {
        AppCompatDelegate.setDefaultNightMode(
                night ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
    }

    private void startGame() {
        String name = etPlayerName.getText().toString().trim();
        if (name.isEmpty()) {
            Toast.makeText(this, R.string.toast_name_empty, Toast.LENGTH_SHORT).show();
            etPlayerName.requestFocus();
            return;
        }

        // จำชื่อล่าสุดไว้ใช้ครั้งหน้า
        prefs.edit().putString(KEY_PLAYER_NAME, name).apply();

        // ระดับความยาก -> ช่วงตัวเลขสูงสุด
        int maxNumber;
        int checkedId = rgDifficulty.getCheckedRadioButtonId();
        if (checkedId == R.id.rbMedium) {
            maxNumber = 20;
        } else if (checkedId == R.id.rbHard) {
            maxNumber = 50;
        } else {
            maxNumber = 10; // ง่าย (ค่าเริ่มต้น)
        }

        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(EXTRA_NAME, name);
        intent.putExtra(EXTRA_MAX_NUMBER, maxNumber);
        intent.putExtra(EXTRA_OPERATOR, spnOperator.getSelectedItemPosition());
        intent.putExtra(EXTRA_MUSIC_ON, swMusic.isChecked());
        startActivity(intent);
    }

    // กด Back ครั้งแรกขึ้น Toast, กดซ้ำภายใน 2 วินาทีจึงออกจากแอป
    private void setupBackPress() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (backPressedOnce) {
                    finish();
                    return;
                }
                backPressedOnce = true;
                Toast.makeText(MainActivity.this,
                        R.string.toast_press_back_again, Toast.LENGTH_SHORT).show();
                handler.postDelayed(() -> backPressedOnce = false, 2000);
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
    }
}