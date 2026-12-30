package app.kharcha.tracker;

import android.os.Bundle;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(VoiceInputPlugin.class);
        registerPlugin(AppLockPlugin.class);
        registerPlugin(PhonePlugin.class);
        super.onCreate(savedInstanceState);
    }
}
