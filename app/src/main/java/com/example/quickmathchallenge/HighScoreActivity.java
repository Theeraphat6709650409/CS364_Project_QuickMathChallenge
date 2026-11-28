
package com.example.quickmathchallenge;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/**
 * ไฟล์ชั่วคราวจากคนที่ 3 เพื่อให้โปรเจค build ผ่านและกดปุ่มจากหน้าเมนูได้
 * คนที่ 5: ลบไฟล์นี้ทิ้งแล้วเขียน HighScoreActivity จริงทับได้เลย
 */
public class HighScoreActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        TextView tv = new TextView(this);
        tv.setTextSize(20);
        tv.setGravity(Gravity.CENTER);
        tv.setText("HighScoreActivity (ชั่วคราว)");

        setContentView(tv);
    }
}

