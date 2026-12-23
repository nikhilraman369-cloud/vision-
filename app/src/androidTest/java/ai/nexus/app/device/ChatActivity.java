package ai.nexus.app.device;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.ViewGroup.LayoutParams;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A small chat app: a box to write in and a send button that only works when something is written, like the real ones. */
public class ChatActivity extends Activity {
    static final String TAG = "FakeChat";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFitsSystemWindows(true);
        TextView log = new TextView(this);
        log.setText("How can I help you today?");
        log.setTextSize(20);
        log.setGravity(Gravity.CENTER);
        page.addView(log, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout row = new LinearLayout(this);
        EditText box = new EditText(this);
        box.setHint("Chat with Claude");
        ImageButton send = new ImageButton(this);
        send.setImageResource(android.R.drawable.ic_menu_send);
        send.setContentDescription("Send message");
        send.setEnabled(false);
        row.addView(box, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        row.addView(send, new LinearLayout.LayoutParams((int) (56 * d), (int) (56 * d)));
        page.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int e) {}
            @Override public void onTextChanged(CharSequence s, int a, int c, int e) { send.setEnabled(s.length() > 0); Log.i(TAG, "box: " + s); }
            @Override public void afterTextChanged(Editable s) {}
        });
        send.setOnClickListener(v -> {
            Log.i(TAG, "sent: " + box.getText());
            log.setText(box.getText());
            box.setText("");
        });
        setContentView(page);
    }

    @Override protected void onResume() { super.onResume(); Log.i(TAG, "in front"); }
}
