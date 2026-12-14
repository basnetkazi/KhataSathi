package com.example.smsledger;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Arrays;

public final class LoginActivity extends Activity {
    private LocalAccount account;
    private EditText username;
    private EditText password;
    private EditText confirmation;
    private TextView message;
    private Button submit;
    private ImageButton biometric;
    private boolean visible;
    private boolean busy;
    private boolean attemptedPhoneUnlock;

    @Override public void onCreate(Bundle state) {
        AppTheme.apply(this);
        super.onCreate(state);
        AppTheme.systemBars(this);
        Privacy.apply(this);
        account = new LocalAccount(this);
        attemptedPhoneUnlock = state != null && state.getBoolean("attempted_phone_unlock");
        render();
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
    }

    @Override protected void onStop() {
        visible = false;
        super.onStop();
    }

    @Override protected void onResume() {
        super.onResume();
        if (account.exists() && account.lockMode().equals("device") && !attemptedPhoneUnlock) {
            attemptedPhoneUnlock = true;
            phoneLogin();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("attempted_phone_unlock", attemptedPhoneUnlock);
        super.onSaveInstanceState(state);
    }

    private void render() {
        boolean dark = AppTheme.dark(this);
        int foreground = dark ? 0xffe6f1ef : 0xff183139;
        int muted = dark ? 0xffadc3c3 : 0xff40575d;
        int accent = dark ? 0xff70d5be : 0xff075d55;
        boolean creating = !account.exists();
        biometric = null;
        confirmation = null;
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(dark ? 0xff111c20 : getColor(R.color.light_background));
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setGravity(Gravity.CENTER);
        form.setPadding(dp(24), dp(28), dp(24), dp(28));
        scroll.addView(form);
        setContentView(scroll);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand);
        logo.setContentDescription(getString(R.string.app_logo_description));
        form.addView(logo, new LinearLayout.LayoutParams(dp(76), dp(76)));
        space(form, 14);
        TextView title = new TextView(this);
        title.setText(getString(R.string.app_name));
        title.setTextColor(foreground);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextSize(27);
        title.setGravity(Gravity.CENTER);
        form.addView(title);
        TextView tagline = new TextView(this);
        tagline.setText("Your book keeping companion");
        tagline.setTextColor(muted);
        tagline.setTextSize(13);
        tagline.setGravity(Gravity.CENTER);
        form.addView(tagline);
        space(form, 24);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        GradientDrawable cardBackground = shape(dark ? 0xff192a2f : getColor(R.color.light_surface), 20,
                dark ? 0xff30474a : getColor(R.color.light_outline));
        card.setBackground(cardBackground);
        form.addView(card, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        TextView heading = new TextView(this);
        heading.setText(creating ? "Create your account" : "Welcome back");
        heading.setTextColor(foreground);
        heading.setTextSize(20);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(heading);
        TextView subtitle = new TextView(this);
        subtitle.setText(creating ? "Set up your private, local account." : "Sign in to your local account.");
        subtitle.setTextColor(muted);
        subtitle.setTextSize(14);
        card.addView(subtitle);
        space(card, 18);
        username = input("Username", InputType.TYPE_CLASS_TEXT, 64);
        card.addView(username);
        space(card, 10);
        password = input("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 256);
        card.addView(password);
        if (creating) {
            space(card, 10);
            confirmation = input("Confirm password",
                    InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 256);
            card.addView(confirmation);
            space(card, 12);
            TextView warning = new TextView(this);
            warning.setText("Use at least 8 characters. Your account is stored only on this device. " +
                    "There is no password recovery; keep your password safe.");
            warning.setTextColor(muted);
            warning.setTextSize(13);
            card.addView(warning);
        }
        space(card, 12);
        message = new TextView(this);
        message.setTextColor(dark ? 0xffffaaa2 : 0xffa83b35);
        message.setTextSize(13);
        card.addView(message);
        submit = new Button(this);
        submit.setText(creating ? "Create account" : "Sign in");
        submit.setAllCaps(false);
        submit.setTextColor(Color.WHITE);
        submit.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        int submitColor = dark ? 0xff087d73 : 0xff075d55;
        submit.setBackground(shape(submitColor, 12, submitColor));
        submit.setOnClickListener(v -> submit());
        card.addView(submit, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
        if (account.exists() && account.biometricEnabled()) {
            space(card, 16);
            biometric = new ImageButton(this);
            biometric.setImageResource(R.drawable.ic_fingerprint);
            biometric.setColorFilter(accent);
            biometric.setContentDescription("Use fingerprint");
            biometric.setBackground(shape(dark ? 0xff23463f : 0xffc9ded4, 18,
                    dark ? 0xff385d55 : getColor(R.color.light_outline)));
            biometric.setOnClickListener(v -> biometricLogin());
            LinearLayout.LayoutParams fingerprint = new LinearLayout.LayoutParams(dp(56), dp(56));
            fingerprint.gravity = Gravity.CENTER_HORIZONTAL;
            card.addView(biometric, fingerprint);
            space(card, 6);
            TextView fingerprintLabel = new TextView(this);
            fingerprintLabel.setText("Use fingerprint");
            fingerprintLabel.setTextColor(muted);
            fingerprintLabel.setTextSize(12);
            fingerprintLabel.setGravity(Gravity.CENTER);
            fingerprintLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            card.addView(fingerprintLabel);
        }
        if (account.exists() && account.lockMode().equals("device")) {
            space(card, 8);
            Button phone = new Button(this);
            phone.setAllCaps(false);
            phone.setText("Unlock with phone screen lock");
            phone.setOnClickListener(v -> phoneLogin());
            card.addView(phone, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));
        }
        space(form, 18);
        TextView privacy = new TextView(this);
        privacy.setText("Your account stays on this device");
        privacy.setTextColor(muted);
        privacy.setTextSize(12);
        privacy.setGravity(Gravity.CENTER);
        form.addView(privacy);
    }

    private EditText input(String hint, int type, int maxLength) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setSingleLine(true);
        field.setInputType(type);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        boolean dark = AppTheme.dark(this);
        field.setTextColor(dark ? 0xffe6f1ef : 0xff183139);
        field.setHintTextColor(dark ? 0xffadc3c3 : 0xff40575d);
        field.setTextSize(15);
        field.setPadding(dp(14), 0, dp(14), 0);
        field.setMinHeight(dp(52));
        field.setBackground(shape(dark ? 0xff20363a : getColor(R.color.light_inset), 12,
                dark ? 0xff385158 : getColor(R.color.light_outline)));
        return field;
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        background.setStroke(dp(1), stroke);
        return background;
    }

    private void submit() {
        if (busy) return;
        String name = username.getText().toString();
        char[] secret = password.getText().toString().toCharArray();
        boolean creating = !account.exists();
        if (creating) {
            char[] repeated = confirmation.getText().toString().toCharArray();
            boolean matches = Arrays.equals(secret, repeated);
            Arrays.fill(repeated, '\0');
            if (!matches) {
                Arrays.fill(secret, '\0');
                message.setText("Passwords do not match.");
                return;
            }
        } else if (account.remainingLockoutMillis() > 0) {
            Arrays.fill(secret, '\0');
            message.setText(account.lockoutMessage());
            return;
        }
        busy = true;
        submit.setEnabled(false);
        if (biometric != null) biometric.setEnabled(false);
        message.setText("");
        new Thread(() -> {
            String error = null;
            String warning = null;
            boolean success = false;
            try {
                if (creating) {
                    account.create(name, secret);
                    success = true;
                } else if (account.verify(name, secret)) {
                    if (account.needsProtectionUpgrade()) {
                        try {
                            account.protectLegacyVerifier();
                        } catch (IllegalStateException e) {
                            android.util.Log.e("SmsLedger", "Could not upgrade local login protection", e);
                            warning = "Signed in, but login protection could not be upgraded. Try again later.";
                        }
                    }
                    account.recordSuccess();
                    success = true;
                } else {
                    account.recordFailedAttempt();
                    error = account.remainingLockoutMillis() > 0
                            ? account.lockoutMessage()
                            : "Incorrect username or password.";
                }
            } catch (IllegalArgumentException | IllegalStateException e) {
                android.util.Log.e("SmsLedger", "Could not complete local login", e);
                error = e.getMessage();
            } finally {
                Arrays.fill(secret, '\0');
            }
            boolean authenticated = success;
            String result = error;
            String upgradeWarning = warning;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                busy = false;
                submit.setEnabled(true);
                if (biometric != null) biometric.setEnabled(true);
                password.setText("");
                if (confirmation != null) confirmation.setText("");
                if (authenticated && visible) {
                    if (upgradeWarning != null) {
                        android.widget.Toast.makeText(this, upgradeWarning, android.widget.Toast.LENGTH_LONG).show();
                    }
                    openLedger();
                }
                else if (authenticated) render();
                else if (creating && account.exists()) render();
                else message.setText(result);
            });
        }).start();
    }

    private void biometricLogin() {
        if (busy) return;
        BiometricUnlock.authenticate(this, false, new BiometricUnlock.Callback() {
            @Override public void success() {
                try {
                    upgradeLegacyAfterDeviceAuth();
                    account.recordSuccess();
                    if (visible && !isFinishing()) openLedger();
                } catch (IllegalStateException e) {
                    message.setText(e.getMessage());
                }
            }
            @Override public void error(String text) {
                if (!isFinishing()) message.setText(text);
            }
        });
    }

    private void phoneLogin() {
        if (busy) return;
        busy = true;
        PhoneScreenUnlock.authenticate(this, new PhoneScreenUnlock.Callback() {
            @Override public void success() {
                busy = false;
                phoneAuthenticated();
            }
            @Override public void error(String text) {
                busy = false;
                if (!isFinishing() && !isDestroyed()) message.setText(text);
            }
        });
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PhoneScreenUnlock.REQUEST) {
            busy = false;
            if (resultCode == RESULT_OK) phoneAuthenticated();
            else message.setText("Phone unlock cancelled. Use your KhataSathi password.");
        }
    }

    private void phoneAuthenticated() {
        if (isFinishing() || isDestroyed()) return;
        try {
            upgradeLegacyAfterDeviceAuth();
            account.recordSuccess();
            openLedger();
        } catch (IllegalStateException e) {
            message.setText(e.getMessage());
        }
    }

    private void upgradeLegacyAfterDeviceAuth() {
        if (!account.needsProtectionUpgrade()) return;
        try {
            account.protectLegacyVerifier();
        } catch (IllegalStateException e) {
            android.util.Log.e("SmsLedger", "Could not upgrade local login protection", e);
            android.widget.Toast.makeText(this, "Login protection could not be upgraded. Try again later.",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void openLedger() {
        try {
            account.signedIn();
        } catch (IllegalStateException e) {
            message.setText(e.getMessage());
            return;
        }
        if (getIntent().getBooleanExtra("reauth", false)) setResult(RESULT_OK);
        else startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    private void space(LinearLayout parent, int height) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private int dp(int value) {
        return (int) (getResources().getDisplayMetrics().density * value + 0.5f);
    }
}
