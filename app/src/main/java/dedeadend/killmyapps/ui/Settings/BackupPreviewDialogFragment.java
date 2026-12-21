
package dedeadend.killmyapps.ui.Settings;

import android.app.Dialog;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import dedeadend.killmyapps.App;
import dedeadend.killmyapps.databinding.DialogBackupPreviewBinding;
import dedeadend.killmyapps.util.BackupManager;

public class BackupPreviewDialogFragment extends DialogFragment {

    public static final String RESULT_KEY = "killmyapps_backup_restored";
    private static final String ARG_BACKUP_URI = "backup_uri";
    private static final String STATE_HANDLED_COMPLETION = "handled_completion";

    public static class PreviewViewModel extends ViewModel {
        static final int STATE_IDLE = 0;
        static final int STATE_LOADING = 1;
        static final int STATE_READY = 2;
        static final int STATE_RESTORING = 3;
        static final int STATE_RESTORED = 4;
        static final int STATE_ERROR = 5;

        final MutableLiveData<Integer> state = new MutableLiveData<>(STATE_IDLE);
        BackupManager.BackupData backupData;
        String errorMessage;

        void load(Context appContext, String uriString) {
            Integer cur = state.getValue();
            if (cur != null && cur != STATE_IDLE) {
                return;
            }
            if (uriString == null) {
                errorMessage = "No backup file was selected.";
                state.setValue(STATE_ERROR);
                return;
            }
            state.setValue(STATE_LOADING);
            Uri backupUri = Uri.parse(uriString);
            App.executorService.execute(() -> {
                BackupManager.BackupData loadedBackup = null;
                String error = null;
                try {
                    loadedBackup = BackupManager.readBackup(appContext, backupUri);
                    if (loadedBackup == null)
                        error = "Could not read this backup file.";
                } catch (Exception e) {
                    error = e.getMessage() == null
                            ? "Could not read this backup file."
                            : e.getMessage();
                }
                BackupManager.BackupData finalBackup = loadedBackup;
                String finalError = error;
                App.handler.post(() -> {
                    if (finalError != null) {
                        errorMessage = finalError;
                        state.setValue(STATE_ERROR);
                        return;
                    }
                    backupData = finalBackup;
                    errorMessage = null;
                    state.setValue(STATE_READY);
                });
            });
        }

        void restore(Context appContext) {
            Integer cur = state.getValue();
            if (backupData == null || cur == null || cur != STATE_READY) {
                return;
            }
            state.setValue(STATE_RESTORING);
            BackupManager.BackupData selectedBackup = backupData;
            App.executorService.execute(() -> {
                String error = null;
                try {
                    BackupManager.restoreBackup(appContext, selectedBackup);
                } catch (Exception e) {
                    error = e.getMessage() == null
                            ? "Could not restore this backup."
                            : e.getMessage();
                }
                String finalError = error;
                App.handler.post(() -> {
                    if (finalError != null) {
                        errorMessage = finalError;
                        state.setValue(STATE_ERROR);
                    } else {
                        state.setValue(STATE_RESTORED);
                    }
                });
            });
        }
    }

    private PreviewViewModel viewModel;
    private DialogBackupPreviewBinding binding;
    private boolean handledCompletion;
    private boolean observerAttached;

    public static BackupPreviewDialogFragment newInstance(@NonNull Uri backupUri) {
        BackupPreviewDialogFragment fragment = new BackupPreviewDialogFragment();
        Bundle args = new Bundle();
        args.putString(ARG_BACKUP_URI, backupUri.toString());
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            handledCompletion = savedInstanceState.getBoolean(STATE_HANDLED_COMPLETION, false);
        }
        viewModel = new ViewModelProvider(this).get(PreviewViewModel.class);
        binding = DialogBackupPreviewBinding.inflate(getLayoutInflater());
        return new AlertDialog.Builder(requireContext())
                .setTitle("Restore backup")
                .setView(binding.getRoot())
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Restore", null)
                .create();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_HANDLED_COMPLETION, handledCompletion);
    }

    @Override
    public void onStart() {
        super.onStart();
        AlertDialog dialog = (AlertDialog) getDialog();
        if (dialog != null) {
            Button restoreButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            restoreButton.setOnClickListener(v ->
                    viewModel.restore(requireContext().getApplicationContext()));
        }
        if (!observerAttached) {
            observerAttached = true;
            viewModel.state.observe(this, this::renderState);
        }
        Bundle args = getArguments();
        String uriString = args != null ? args.getString(ARG_BACKUP_URI) : null;
        viewModel.load(requireContext().getApplicationContext(), uriString);
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }

    private void renderState(Integer state) {
        if (state == null || binding == null || getDialog() == null)
            return;
        AlertDialog dialog = (AlertDialog) getDialog();
        Button restoreButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        Button cancelButton = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);

        switch (state) {
            case PreviewViewModel.STATE_LOADING:
                setCancelable(true);
                showLoading("Reading and checking backup...");
                restoreButton.setEnabled(false);
                cancelButton.setEnabled(true);
                break;
            case PreviewViewModel.STATE_READY:
                setCancelable(true);
                showBackupDetails(viewModel.backupData);
                restoreButton.setEnabled(viewModel.backupData != null);
                cancelButton.setEnabled(true);
                break;
            case PreviewViewModel.STATE_RESTORING:
                setCancelable(false);
                showLoading("Restoring Selection and Settings...");
                restoreButton.setEnabled(false);
                cancelButton.setEnabled(false);
                break;
            case PreviewViewModel.STATE_RESTORED:
                if (!handledCompletion && isAdded()) {
                    handledCompletion = true;
                    setCancelable(true);
                    getParentFragmentManager().setFragmentResult(RESULT_KEY, new Bundle());
                    Toast.makeText(
                            requireContext().getApplicationContext(),
                            "Backup restored successfully",
                            Toast.LENGTH_LONG
                    ).show();
                    dismissAllowingStateLoss();
                }
                break;
            case PreviewViewModel.STATE_ERROR:
                setCancelable(true);
                showError(viewModel.errorMessage == null
                        ? "Could not read this backup file."
                        : viewModel.errorMessage);
                restoreButton.setEnabled(false);
                cancelButton.setEnabled(true);
                break;
            default:
                break;
        }
    }

    private void showBackupDetails(BackupManager.BackupData backup) {
        if (binding == null || backup == null)
            return;
        binding.backupPreviewProgress.setVisibility(View.GONE);
        binding.backupPreviewLoadingText.setVisibility(View.GONE);
        binding.backupPreviewError.setVisibility(View.GONE);
        binding.backupPreviewDetails.setVisibility(View.VISIBLE);
        binding.backupPreviewFileName.setText(backup.getFileName());
        binding.backupPreviewDate.setText(backup.getFormattedCreatedAt());
        binding.backupPreviewAppVersion.setText(backup.getAppVersion());
        binding.backupPreviewSelectionMode.setText(
                backup.getSelectionMode() == 0
                        ? "Exclude selected apps"
                        : "Include selected apps only"
        );
        binding.backupPreviewPackageCount.setText(String.valueOf(backup.getPackageCount()));
        binding.backupPreviewSettingsCount.setText(String.valueOf(backup.getSettingsCount()));
    }

    private void showLoading(String message) {
        if (binding == null)
            return;
        binding.backupPreviewProgress.setVisibility(View.VISIBLE);
        binding.backupPreviewLoadingText.setVisibility(View.VISIBLE);
        binding.backupPreviewLoadingText.setText(message);
        binding.backupPreviewError.setVisibility(View.GONE);
        binding.backupPreviewDetails.setVisibility(View.GONE);
    }

    private void showError(String message) {
        if (binding == null)
            return;
        binding.backupPreviewProgress.setVisibility(View.GONE);
        binding.backupPreviewLoadingText.setVisibility(View.GONE);
        binding.backupPreviewDetails.setVisibility(View.GONE);
        binding.backupPreviewError.setVisibility(View.VISIBLE);
        binding.backupPreviewError.setText(message);
        AlertDialog dialog = (AlertDialog) getDialog();
        if (dialog != null)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
    }
}
