package app.kharcha.tracker;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Fingerprint / face unlock with the phone's PIN, pattern or password as backup.
 * Uses the system BiometricPrompt, so no fingerprint data ever reaches the app.
 */
@CapacitorPlugin(name = "AppLock")
public class AppLockPlugin extends Plugin {

    private static final int AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL;

    @PluginMethod
    public void status(PluginCall call) {
        KeyguardManager km = (KeyguardManager) getContext().getSystemService(Context.KEYGUARD_SERVICE);
        boolean secure = km != null && km.isDeviceSecure();
        int bio = BiometricManager.from(getContext()).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK);
        JSObject r = new JSObject();
        r.put("deviceSecure", secure);
        r.put("biometric", bio == BiometricManager.BIOMETRIC_SUCCESS);
        call.resolve(r);
    }

    @PluginMethod
    public void authenticate(PluginCall call) {
        final String title = call.getString("title", "Unlock Kharcha");
        final String subtitle = call.getString("subtitle", "Use your fingerprint");
        getActivity().runOnUiThread(() -> {
            try {
                FragmentActivity activity = (FragmentActivity) getActivity();
                BiometricPrompt prompt = new BiometricPrompt(activity, ContextCompat.getMainExecutor(getContext()), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                        JSObject r = new JSObject();
                        r.put("ok", true);
                        call.resolve(r);
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                        JSObject r = new JSObject();
                        r.put("ok", false);
                        r.put("code", errorCode);
                        r.put("message", errString.toString());
                        call.resolve(r);
                    }
                });
                BiometricPrompt.PromptInfo.Builder info = new BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle(subtitle);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    info.setAllowedAuthenticators(AUTH);
                } else {
                    info.setDeviceCredentialAllowed(true);
                }
                prompt.authenticate(info.build());
            } catch (Exception e) {
                JSObject r = new JSObject();
                r.put("ok", false);
                r.put("code", -1);
                r.put("message", e.getMessage());
                call.resolve(r);
            }
        });
    }
}
