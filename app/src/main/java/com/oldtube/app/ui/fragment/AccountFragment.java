package com.oldtube.app.ui.fragment;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.DecodeFormat;
import com.bumptech.glide.request.RequestOptions;
import com.oldtube.app.R;
import com.oldtube.app.auth.AuthPrefs;
import com.oldtube.app.auth.GoogleAuthManager;
import com.oldtube.app.util.QrCodeHelper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Google Account Login via OAuth 2.0 Device Flow (ideal for Android 4.4 KitKat)
 * + OAuth Client configuration & KitKat default playback quality settings.
 */
public class AccountFragment extends Fragment {

    public interface AuthStateListener {
        void onAuthStateChanged();
    }

    private View cardLoggedIn;
    private View cardLoggedOut;
    private View cardDeviceCode;

    private ImageView ivAvatar;
    private TextView tvUserName;
    private TextView tvUserEmail;
    private Button btnLogout;

    private EditText etClientId;
    private EditText etClientSecret;
    private Button btnSaveOAuth;
    private Button btnPasteJson;
    private Button btnStartLogin;

    private ImageView ivQrCode;
    private TextView tvVerificationUrl;
    private TextView tvUserCode;
    private TextView tvPollStatus;
    private ProgressBar progressPoll;
    private Button btnCopyCode;
    private Button btnCancelLogin;

    private RadioGroup rgQuality;
    private RadioGroup rgAudioLang;
    private CheckBox cbKeepPlayingScreenOff;

    private AuthPrefs authPrefs;
    private GoogleAuthManager authManager;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean isPolling = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_account, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        authPrefs = new AuthPrefs(requireContext());
        authManager = new GoogleAuthManager(requireContext());

        cardLoggedIn = view.findViewById(R.id.card_logged_in);
        cardLoggedOut = view.findViewById(R.id.card_logged_out);
        cardDeviceCode = view.findViewById(R.id.card_device_code);

        ivAvatar = view.findViewById(R.id.iv_user_avatar);
        tvUserName = view.findViewById(R.id.tv_user_name);
        tvUserEmail = view.findViewById(R.id.tv_user_email);
        btnLogout = view.findViewById(R.id.btn_logout);

        etClientId = view.findViewById(R.id.et_client_id);
        etClientSecret = view.findViewById(R.id.et_client_secret);
        btnSaveOAuth = view.findViewById(R.id.btn_save_oauth);
        btnPasteJson = view.findViewById(R.id.btn_paste_oauth_json);
        btnStartLogin = view.findViewById(R.id.btn_start_google_login);

        ivQrCode = view.findViewById(R.id.iv_qr_code);
        tvVerificationUrl = view.findViewById(R.id.tv_verification_url);
        tvUserCode = view.findViewById(R.id.tv_user_code);
        tvPollStatus = view.findViewById(R.id.tv_poll_status);
        progressPoll = view.findViewById(R.id.progress_poll);
        btnCopyCode = view.findViewById(R.id.btn_copy_code);
        btnCancelLogin = view.findViewById(R.id.btn_cancel_login);

        rgQuality = view.findViewById(R.id.rg_default_quality);
        rgAudioLang = view.findViewById(R.id.rg_default_audio_lang);
        cbKeepPlayingScreenOff = view.findViewById(R.id.cb_keep_playing_screen_off);

        etClientId.setText(authPrefs.getClientId());
        etClientSecret.setText(authPrefs.getClientSecret());

        setupQualityRadio();
        setupAudioLangRadio();
        setupKeepPlayingCheckbox();
        bindClicks();
        refreshUiState();
    }

    private void setupQualityRadio() {
        int q = authPrefs.getPreferredQualityHeight();
        if (q <= 360) rgQuality.check(R.id.rb_360p);
        else if (q <= 480) rgQuality.check(R.id.rb_480p);
        else rgQuality.check(R.id.rb_720p);

        rgQuality.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (checkedId == R.id.rb_360p) authPrefs.setPreferredQualityHeight(360);
                else if (checkedId == R.id.rb_480p) authPrefs.setPreferredQualityHeight(480);
                else authPrefs.setPreferredQualityHeight(720);
            }
        });
    }

    private void setupAudioLangRadio() {
        String lang = authPrefs.getPreferredAudioLang();
        if (AuthPrefs.AUDIO_LANG_ID.equals(lang)) {
            rgAudioLang.check(R.id.rb_audio_id);
        } else if (AuthPrefs.AUDIO_LANG_EN.equals(lang)) {
            rgAudioLang.check(R.id.rb_audio_en);
        } else {
            rgAudioLang.check(R.id.rb_audio_original);
        }

        rgAudioLang.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                if (checkedId == R.id.rb_audio_id) {
                    authPrefs.setPreferredAudioLang(AuthPrefs.AUDIO_LANG_ID);
                } else if (checkedId == R.id.rb_audio_en) {
                    authPrefs.setPreferredAudioLang(AuthPrefs.AUDIO_LANG_EN);
                } else {
                    authPrefs.setPreferredAudioLang(AuthPrefs.AUDIO_LANG_ORIGINAL);
                }
            }
        });
    }

    private void setupKeepPlayingCheckbox() {
        cbKeepPlayingScreenOff.setChecked(authPrefs.isKeepPlayingScreenOff());
        cbKeepPlayingScreenOff.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                authPrefs.setKeepPlayingScreenOff(isChecked);
            }
        });
    }

    private void bindClicks() {
        btnSaveOAuth.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String id = etClientId.getText().toString().trim();
                String sec = etClientSecret.getText().toString().trim();
                if (id.contains("@")) {
                    showEmailWarningDialog();
                    return;
                }
                authPrefs.saveOAuthClient(id, sec);
                Toast.makeText(requireContext(), R.string.toast_oauth_saved, Toast.LENGTH_SHORT).show();
            }
        });

        btnPasteJson.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showPasteJsonDialog();
            }
        });

        btnStartLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String id = etClientId.getText().toString().trim();
                String sec = etClientSecret.getText().toString().trim();
                if (id.contains("@")) {
                    showEmailWarningDialog();
                    return;
                }
                authPrefs.saveOAuthClient(id, sec);
                if (!authPrefs.hasOAuthClientConfigured()) {
                    Toast.makeText(requireContext(),
                            R.string.toast_fill_oauth_first,
                            Toast.LENGTH_LONG).show();
                    return;
                }
                startDeviceLoginFlow();
            }
        });

        btnCopyCode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(
                            getString(R.string.label_google_code), tvUserCode.getText().toString()));
                    Toast.makeText(requireContext(),
                            getString(R.string.toast_code_copied, tvUserCode.getText().toString()),
                            Toast.LENGTH_SHORT).show();
                }
            }
        });

        btnCancelLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                isPolling = false;
                cardDeviceCode.setVisibility(View.GONE);
                btnStartLogin.setEnabled(true);
            }
        });

        btnLogout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        authManager.logout();
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!isAdded()) return;
                                refreshUiState();
                                notifyHostAuthChanged();
                                Toast.makeText(requireContext(), R.string.toast_logged_out, Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                });
            }
        });
    }

    private void showEmailWarningDialog() {
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_not_email_title)
                .setMessage(R.string.dialog_not_email_msg)
                .setPositiveButton(R.string.action_understood, null)
                .show();
    }

    private void showPasteJsonDialog() {
        final EditText input = new EditText(requireContext());
        input.setHint(R.string.hint_paste_json);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        input.setMaxLines(8);

        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.dialog_import_json_title)
                .setView(input)
                .setPositiveButton(R.string.action_import, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            String[] pair = GoogleAuthManager.parseOAuthJson(input.getText().toString());
                            etClientId.setText(pair[0]);
                            etClientSecret.setText(pair[1]);
                            authPrefs.saveOAuthClient(pair[0], pair[1]);
                            Toast.makeText(requireContext(), R.string.toast_json_imported, Toast.LENGTH_SHORT).show();
                        } catch (Exception e) {
                            Toast.makeText(requireContext(),
                                    getString(R.string.error_invalid_json, e.getMessage()),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void startDeviceLoginFlow() {
        btnStartLogin.setEnabled(false);
        cardDeviceCode.setVisibility(View.VISIBLE);
        tvPollStatus.setText(R.string.status_requesting_code);
        progressPoll.setVisibility(View.VISIBLE);
        isPolling = true;

        executor.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final GoogleAuthManager.DeviceCodeResult codeRes = authManager.requestDeviceCode();
                    final Bitmap qr = QrCodeHelper.generateQrBitmap(codeRes.verificationUrl, 320);

                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            tvVerificationUrl.setText(codeRes.verificationUrl);
                            tvUserCode.setText(codeRes.userCode);
                            if (qr != null) {
                                ivQrCode.setImageBitmap(qr);
                            }
                            tvPollStatus.setText(R.string.status_waiting_code);
                        }
                    });

                    int intervalSec = codeRes.intervalSec;
                    long deadline = System.currentTimeMillis() + (codeRes.expiresInSec * 1000L);

                    while (isPolling && System.currentTimeMillis() < deadline) {
                        try {
                            Thread.sleep(intervalSec * 1000L);
                        } catch (InterruptedException ie) {
                            break;
                        }
                        if (!isPolling) break;

                        final GoogleAuthManager.PollResult poll = authManager.pollForToken(codeRes.deviceCode);
                        if (poll.status == GoogleAuthManager.PollStatus.SUCCESS) {
                            isPolling = false;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!isAdded()) return;
                                    cardDeviceCode.setVisibility(View.GONE);
                                    btnStartLogin.setEnabled(true);
                                    refreshUiState();
                                    notifyHostAuthChanged();
                                    Toast.makeText(requireContext(), R.string.toast_google_login_success, Toast.LENGTH_SHORT).show();
                                }
                            });
                            return;
                        } else if (poll.status == GoogleAuthManager.PollStatus.SLOW_DOWN) {
                            intervalSec += 5;
                        } else if (poll.status != GoogleAuthManager.PollStatus.PENDING) {
                            isPolling = false;
                            mainHandler.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!isAdded()) return;
                                    progressPoll.setVisibility(View.GONE);
                                    btnStartLogin.setEnabled(true);
                                    tvPollStatus.setText(getString(R.string.failed_prefix, poll.errorMessage));
                                }
                            });
                            return;
                        }
                    }
                } catch (final Exception e) {
                    isPolling = false;
                    mainHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (!isAdded()) return;
                            progressPoll.setVisibility(View.GONE);
                            btnStartLogin.setEnabled(true);
                            tvPollStatus.setText(getString(R.string.error_prefix, e.getMessage()));
                        }
                    });
                }
            }
        });
    }

    private void refreshUiState() {
        boolean loggedIn = authPrefs.isLoggedIn();
        cardLoggedIn.setVisibility(loggedIn ? View.VISIBLE : View.GONE);
        cardLoggedOut.setVisibility(loggedIn ? View.GONE : View.VISIBLE);

        if (loggedIn) {
            String name = authPrefs.getUserName();
            String email = authPrefs.getUserEmail();
            tvUserName.setText(!name.isEmpty() ? name : getString(R.string.google_connected_name));
            tvUserEmail.setText(!email.isEmpty() ? email : getString(R.string.youtube_session_active));

            String avatar = authPrefs.getUserAvatar();
            if (!avatar.isEmpty()) {
                Glide.with(this)
                        .load(avatar)
                        .apply(new RequestOptions()
                                .format(DecodeFormat.PREFER_RGB_565)
                                .circleCrop()
                                .placeholder(R.drawable.ic_account))
                        .into(ivAvatar);
            } else {
                ivAvatar.setImageResource(R.drawable.ic_account);
            }
        }
    }

    private void notifyHostAuthChanged() {
        if (getActivity() instanceof AuthStateListener) {
            ((AuthStateListener) getActivity()).onAuthStateChanged();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        isPolling = false;
        executor.shutdownNow();
    }
}
