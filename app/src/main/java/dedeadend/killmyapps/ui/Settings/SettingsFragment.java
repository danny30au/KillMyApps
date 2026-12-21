package dedeadend.killmyapps.ui.Settings;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.RadioGroup;
import android.widget.SeekBar;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.databinding.FragmentSettingsBinding;
import dedeadend.killmyapps.util.BackupManager;
import dedeadend.killmyapps.util.CapsuleToast;

public class SettingsFragment extends Fragment {

    private FragmentSettingsBinding binding;
    private SettingsViewModel settingsViewModel;

    private boolean trackingDelaySeekBar;
    private boolean trackingTimeSeekBar;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        settingsViewModel = new ViewModelProvider(this).get(SettingsViewModel.class);
        binding = FragmentSettingsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setObservers();
        setListeners();
        getParentFragmentManager().setFragmentResultListener(
                BackupPreviewDialogFragment.RESULT_KEY,
                getViewLifecycleOwner(),
                (requestKey, result) -> settingsViewModel.reloadSettings()
        );
    }

    @Override
    public void onStop() {
        if (binding != null) {
            binding.github.animate().cancel();
            binding.github.setScaleX(1f);
            binding.github.setScaleY(1f);
            binding.telegram.animate().cancel();
            binding.telegram.setScaleX(1f);
            binding.telegram.setScaleY(1f);
        }
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private static void checkRadioIfNeeded(RadioGroup group, int id) {
        if (group.getCheckedRadioButtonId() != id) {
            group.check(id);
        }
    }

    private static void setCheckedIfNeeded(CheckBox box, boolean checked) {
        if (box.isChecked() != checked) {
            box.setChecked(checked);
        }
    }

    private void setObservers() {
        settingsViewModel.getThemeMode().observe(getViewLifecycleOwner(), integer -> {
            if (integer == 0)
                checkRadioIfNeeded(binding.themeSettings, binding.autoTheme.getId());
            else if (integer == 1)
                checkRadioIfNeeded(binding.themeSettings, binding.lightTheme.getId());
            else if (integer == 2)
                checkRadioIfNeeded(binding.themeSettings, binding.darkTheme.getId());
        });
        settingsViewModel.getKillerMode().observe(getViewLifecycleOwner(), integer -> {
            if (integer == 1)
                checkRadioIfNeeded(binding.killerModeSettings, binding.rootMode.getId());
            else if (integer == 2)
                checkRadioIfNeeded(binding.killerModeSettings, binding.shizukuMode.getId());
            else if (integer == 3)
                checkRadioIfNeeded(binding.killerModeSettings, binding.shizukuPlusMode.getId());
            else
                binding.killerModeSettings.clearCheck();
        });
        settingsViewModel.getKillLevel().observe(getViewLifecycleOwner(), integer -> {
            if (integer == 0)
                checkRadioIfNeeded(binding.killLevelSettings, binding.killLevelSoft.getId());
            else if (integer == 1)
                checkRadioIfNeeded(binding.killLevelSettings, binding.killLevelDeep.getId());
            else if (integer == 2)
                checkRadioIfNeeded(binding.killLevelSettings, binding.killLevelKiller.getId());
        });
        settingsViewModel.getListMode().observe(getViewLifecycleOwner(), integer -> {
            if (integer == 0)
                checkRadioIfNeeded(binding.listModeSettings, binding.userMode.getId());
            else if (integer == 1)
                checkRadioIfNeeded(binding.listModeSettings, binding.launcherMode.getId());
            else if (integer == 2)
                checkRadioIfNeeded(binding.listModeSettings, binding.systemMode.getId());
        });
        settingsViewModel.getSelectionMode().observe(getViewLifecycleOwner(), integer -> {
            if (integer == 0)
                checkRadioIfNeeded(binding.selectionModeSettings, binding.excludeMode.getId());
            else if (integer == 1)
                checkRadioIfNeeded(binding.selectionModeSettings, binding.includeMode.getId());
        });
        settingsViewModel.getHideKillMyApps().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideKillMyApps, v));
        settingsViewModel.getHideDefaultLauncher().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideDefaultLauncher, v));
        settingsViewModel.getHideDefaultAlarm().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideDefaultAlarm, v));
        settingsViewModel.getHideDefaultKeyboard().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideDefaultKeyboard, v));
        settingsViewModel.getHideDefaultDialer().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideDefaultDialer, v));
        settingsViewModel.getHideDefaultSMS().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideDefaultSms, v));
        settingsViewModel.getHideCriticalSystemApps().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.hideCriticalSystemApps, v));
        settingsViewModel.getShowAppsPkgName().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.showPkgname, v));
        settingsViewModel.getClickToAppInfo().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.clickToAppInfo, v));
        settingsViewModel.getLongClickToMenu().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.longClickToMenu, v));
        settingsViewModel.getShowScrollAnimation().observe(getViewLifecycleOwner(), v -> setCheckedIfNeeded(binding.showScrollAnimation, v));
        settingsViewModel.getScreenOffAutoKill().observe(getViewLifecycleOwner(), enabled -> {
            setCheckedIfNeeded(binding.screenOffAutoKill, enabled);
            binding.screenOffAutoKillDelayLayout.setVisibility(enabled ? View.VISIBLE : View.GONE);
        });
        settingsViewModel.getScreenOffAutoKillDelay().observe(getViewLifecycleOwner(), integer -> {
            if (binding.screenOffAutoKillDelaySeekbar.getProgress() != integer)
                binding.screenOffAutoKillDelaySeekbar.setProgress(integer);
            updateDelayLabel(integer);
        });
        settingsViewModel.getScheduledAutoKill().observe(getViewLifecycleOwner(), enabled -> {
            setCheckedIfNeeded(binding.scheduledAutoKill, enabled);
            binding.scheduledAutoKillTimeLayout.setVisibility(enabled ? View.VISIBLE : View.GONE);
        });
        settingsViewModel.getScheduledAutoKillTime().observe(getViewLifecycleOwner(), integer -> {
            if (binding.scheduledAutoKillTimeSeekbar.getProgress() != integer)
                binding.scheduledAutoKillTimeSeekbar.setProgress(integer);
            updateScheduledTimeLabel(integer);
        });
    }

    private void updateDelayLabel(int minutes) {
        if (binding == null) return;
        if (minutes == 0)
            binding.screenOffAutoKillDelayText.setText("Delay: Off");
        else if (minutes == 1)
            binding.screenOffAutoKillDelayText.setText("Delay: 1 Minute");
        else
            binding.screenOffAutoKillDelayText.setText("Delay: " + minutes + " Minutes");
    }

    private void updateScheduledTimeLabel(int timeSlot) {
        if (binding == null) return;
        int hour = timeSlot / 2;
        StringBuilder time = new StringBuilder("Around: ");
        if (hour < 10) time.append('0');
        time.append(hour).append(':').append((timeSlot % 2 == 0) ? "00" : "30");
        binding.scheduledAutoKillTimeText.setText(time);
    }

    private void setListeners() {
        binding.themeSettings.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == binding.autoTheme.getId())
                settingsViewModel.setThemeMode(0);
            else if (checkedId == binding.lightTheme.getId())
                settingsViewModel.setThemeMode(1);
            else if (checkedId == binding.darkTheme.getId())
                settingsViewModel.setThemeMode(2);
        });

        binding.killerModeSettings.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == binding.rootMode.getId())
                settingsViewModel.setKillerMode(1);
            else if (checkedId == binding.shizukuMode.getId())
                settingsViewModel.setKillerMode(2);
            else if (checkedId == binding.shizukuPlusMode.getId())
                settingsViewModel.setKillerMode(3);
        });

        binding.killLevelSettings.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == binding.killLevelSoft.getId())
                settingsViewModel.setKillLevel(0);
            else if (checkedId == binding.killLevelDeep.getId())
                settingsViewModel.setKillLevel(1);
            else if (checkedId == binding.killLevelKiller.getId())
                settingsViewModel.setKillLevel(2);
        });

        binding.listModeSettings.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == binding.userMode.getId())
                settingsViewModel.setListMode(0);
            else if (checkedId == binding.launcherMode.getId())
                settingsViewModel.setListMode(1);
            else if (checkedId == binding.systemMode.getId())
                settingsViewModel.setListMode(2);
        });

        binding.selectionModeSettings.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == binding.excludeMode.getId())
                settingsViewModel.setSelectionMode(0);
            else if (checkedId == binding.includeMode.getId())
                settingsViewModel.setSelectionMode(1);
        });

        binding.hideKillMyApps.setOnClickListener(v -> settingsViewModel.setHideKillMyApps(binding.hideKillMyApps.isChecked()));
        binding.hideDefaultLauncher.setOnClickListener(v -> settingsViewModel.setHideDefaultLauncher(binding.hideDefaultLauncher.isChecked()));
        binding.hideDefaultAlarm.setOnClickListener(v -> settingsViewModel.setHideDefaultAlarm(binding.hideDefaultAlarm.isChecked()));
        binding.hideDefaultKeyboard.setOnClickListener(v -> settingsViewModel.setHideDefaultKeyboard(binding.hideDefaultKeyboard.isChecked()));
        binding.hideDefaultDialer.setOnClickListener(v -> settingsViewModel.setHideDefaultDialer(binding.hideDefaultDialer.isChecked()));
        binding.hideDefaultSms.setOnClickListener(v -> settingsViewModel.setHideDefaultSMS(binding.hideDefaultSms.isChecked()));
        binding.hideCriticalSystemApps.setOnClickListener(v -> settingsViewModel.setHideCriticalSystemApps(binding.hideCriticalSystemApps.isChecked()));
        binding.showPkgname.setOnClickListener(v -> settingsViewModel.setShowAppsPkgName(binding.showPkgname.isChecked()));
        binding.clickToAppInfo.setOnClickListener(v -> settingsViewModel.setClickToAppInfo(binding.clickToAppInfo.isChecked()));
        binding.longClickToMenu.setOnClickListener(v -> settingsViewModel.setLongClickToMenu(binding.longClickToMenu.isChecked()));
        binding.showScrollAnimation.setOnClickListener(v -> settingsViewModel.setShowScrollAnimation(binding.showScrollAnimation.isChecked()));

        binding.screenOffAutoKill.setOnClickListener(v -> {
            boolean isChecked = binding.screenOffAutoKill.isChecked();
            if (isChecked && needsNotificationPermission()) {
                settingsViewModel.setPendingNotificationToggle(1);
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
            settingsViewModel.setScreenOffAutoKill(isChecked);
        });

        binding.screenOffAutoKillDelaySeekbar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    updateDelayLabel(progress);
                    if (!trackingDelaySeekBar) {
                        settingsViewModel.setScreenOffAutoKillDelay(progress);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                trackingDelaySeekBar = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                trackingDelaySeekBar = false;
                settingsViewModel.setScreenOffAutoKillDelay(seekBar.getProgress());
            }
        });

        binding.scheduledAutoKill.setOnClickListener(v -> {
            boolean isChecked = binding.scheduledAutoKill.isChecked();
            if (isChecked && needsNotificationPermission()) {
                settingsViewModel.setPendingNotificationToggle(2);
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
            settingsViewModel.setScheduledAutoKill(isChecked);
        });

        binding.scheduledAutoKillTimeSeekbar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    updateScheduledTimeLabel(progress);
                    if (!trackingTimeSeekBar) {
                        settingsViewModel.setScheduledAutoKillTime(progress);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                trackingTimeSeekBar = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                trackingTimeSeekBar = false;
                settingsViewModel.setScheduledAutoKillTime(seekBar.getProgress());
            }
        });

        binding.github.setOnClickListener(v -> openExternalLink(v, "https://github.com/dedeadend/KillMyApps/"));
        binding.telegram.setOnClickListener(v -> openExternalLink(v, "https://t.me/dedeadend_projects/"));
        binding.backupButton.setOnClickListener(view -> {
            try {
                createBackupLauncher.launch(BackupManager.createDefaultFileName());
            } catch (ActivityNotFoundException e) {
                CapsuleToast.showInfo(getActivity(), "No file picker app found");
            }
        });
        binding.restoreButton.setOnClickListener(view -> {
            try {
                openBackupLauncher.launch(new String[]{BackupManager.MIME_TYPE});
            } catch (ActivityNotFoundException e) {
                CapsuleToast.showInfo(getActivity(), "No file picker app found");
            }
        });
    }

    private boolean needsNotificationPermission() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    private void openExternalLink(View v, String url) {
        v.animate().cancel();
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120L).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
        ).start();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            CapsuleToast.showInfo(getActivity(), "No browser app found to open link");
        }
    }

    private final ActivityResultLauncher<String> requestNotificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), isGranted -> {
                int pending = settingsViewModel.consumePendingNotificationToggle();
                if (isGranted) {
                    if (pending == 1)
                        settingsViewModel.setScreenOffAutoKill(true);
                    else if (pending == 2)
                        settingsViewModel.setScheduledAutoKill(true);
                } else {
                    if (binding != null) {
                        if (pending == 1)
                            binding.screenOffAutoKill.setChecked(Boolean.TRUE.equals(settingsViewModel.getScreenOffAutoKill().getValue()));
                        else if (pending == 2)
                            binding.scheduledAutoKill.setChecked(Boolean.TRUE.equals(settingsViewModel.getScheduledAutoKill().getValue()));
                    }
                    CapsuleToast.showInfo(getActivity(), "Notification permission is required to keep the auto killer service alive");
                }
            });

    private final ActivityResultLauncher<String> createBackupLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.CreateDocument(BackupManager.MIME_TYPE),
                    uri -> {
                        if (uri == null) return;

                        Context appContext = requireContext().getApplicationContext();
                        App.executorService.execute(() -> {
                            String message;
                            try {
                                BackupManager.writeBackup(appContext, uri);
                                message = "Backup saved successfully";
                            } catch (Exception e) {
                                String detail = e.getMessage();
                                message = detail == null ? "Backup failed." : "Backup failed: " + detail;
                            }
                            String finalMessage = message;
                            App.handler.post(() -> {
                                if (isAdded()) {
                                    CapsuleToast.showInfo(getActivity(), finalMessage);
                                }
                            });
                        });
                    }
            );

    private final ActivityResultLauncher<String[]> openBackupLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.OpenDocument(),
                    uri -> {
                        if (uri != null
                                && isAdded()
                                && !getParentFragmentManager().isStateSaved()
                                && getParentFragmentManager().findFragmentByTag("backup_preview") == null) {
                            BackupPreviewDialogFragment.newInstance(uri)
                                    .show(getParentFragmentManager(), "backup_preview");
                        }
                    }
            );
}