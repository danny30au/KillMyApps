package dedeadend.killmyapps.ui.Settings

import android.app.Dialog
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import dedeadend.killmyapps.App
import dedeadend.killmyapps.databinding.DialogBackupPreviewBinding
import dedeadend.killmyapps.util.BackupManager

class BackupPreviewDialogFragment : DialogFragment() {

    private var backupData: BackupManager.BackupData? = null
    private var loadingStarted = false
    private var restoring = false
    private var viewGeneration = 0
    private var binding: DialogBackupPreviewBinding? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val inflated = DialogBackupPreviewBinding.inflate(layoutInflater)
        binding = inflated
        return AlertDialog.Builder(requireContext())
            .setTitle("Restore backup")
            .setView(inflated.root)
            .setNegativeButton("Cancel") { _, _ -> dismiss() }
            .setPositiveButton("Restore", null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        val alertDialog = dialog as? AlertDialog
        if (alertDialog != null) {
            val restoreButton = alertDialog.getButton(AlertDialog.BUTTON_POSITIVE)
            restoreButton.isEnabled = backupData != null && !restoring
            restoreButton.setOnClickListener { restoreSelectedBackup() }
        }
        if (!loadingStarted) {
            loadSelectedBackup()
        }
    }

    override fun onDestroyView() {
        viewGeneration++
        loadingStarted = false
        binding = null
        super.onDestroyView()
    }

    private fun loadSelectedBackup() {
        if (binding == null || loadingStarted) return
        loadingStarted = true
        showLoading("Reading and checking backup...")
        val uriString = arguments?.getString(ARG_BACKUP_URI)
        if (uriString == null) {
            showError("No backup file was selected.")
            return
        }
        val backupUri = Uri.parse(uriString)
        val appContext = requireContext().applicationContext
        val requestGeneration = viewGeneration
        val executor = App.executorService
        if (executor == null) {
            showError("Could not read this backup file.")
            return
        }
        executor.execute {
            var loadedBackup: BackupManager.BackupData? = null
            var error: String? = null
            try {
                loadedBackup = BackupManager.readBackup(appContext, backupUri)
            } catch (e: Exception) {
                error = e.message ?: "Could not read this backup file."
            }
            val finalBackup = loadedBackup
            val finalError = error
            App.handler?.post {
                if (!isAdded ||
                    binding == null ||
                    dialog == null ||
                    requestGeneration != viewGeneration
                ) {
                    return@post
                }
                if (finalError != null || finalBackup == null) {
                    showError(finalError ?: "Could not read this backup file.")
                    return@post
                }
                backupData = finalBackup
                showBackupDetails(finalBackup)
                (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
            }
        }
    }

    private fun showBackupDetails(backup: BackupManager.BackupData) {
        val b = binding ?: return
        b.backupPreviewProgress.visibility = View.GONE
        b.backupPreviewLoadingText.visibility = View.GONE
        b.backupPreviewError.visibility = View.GONE
        b.backupPreviewDetails.visibility = View.VISIBLE
        b.backupPreviewFileName.text = backup.fileName
        b.backupPreviewDate.text = backup.formattedCreatedAt
        b.backupPreviewAppVersion.text = backup.appVersion
        b.backupPreviewSelectionMode.text = if (backup.selectionMode == 0) {
            "Exclude selected apps"
        } else {
            "Include selected apps only"
        }
        b.backupPreviewPackageCount.text = backup.packageCount.toString()
        b.backupPreviewSettingsCount.text = backup.settingsCount.toString()
    }

    private fun showLoading(message: String) {
        val b = binding ?: return
        b.backupPreviewProgress.visibility = View.VISIBLE
        b.backupPreviewLoadingText.visibility = View.VISIBLE
        b.backupPreviewLoadingText.text = message
        b.backupPreviewError.visibility = View.GONE
        b.backupPreviewDetails.visibility = View.GONE
    }

    private fun showError(message: String) {
        val b = binding ?: return
        b.backupPreviewProgress.visibility = View.GONE
        b.backupPreviewLoadingText.visibility = View.GONE
        b.backupPreviewDetails.visibility = View.GONE
        b.backupPreviewError.visibility = View.VISIBLE
        b.backupPreviewError.text = message
        (dialog as? AlertDialog)?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = false
    }

    private fun restoreSelectedBackup() {
        val selectedBackup = backupData
        if (selectedBackup == null || restoring || binding == null) return

        restoring = true
        isCancelable = false
        (dialog as? AlertDialog)?.let { alertDialog ->
            alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
        }

        showLoading("Restoring Selection and Settings...")
        val appContext = requireContext().applicationContext
        val requestGeneration = viewGeneration
        val executor = App.dbExecutorService ?: App.executorService
        if (executor == null) {
            restoring = false
            isCancelable = true
            showError("Could not restore this backup.")
            (dialog as? AlertDialog)?.let { alertDialog ->
                alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
            }
            return
        }

        executor.execute {
            var error: String? = null
            try {
                BackupManager.restoreBackup(appContext, selectedBackup, false)
            } catch (e: Exception) {
                error = e.message ?: "Could not restore this backup."
            }
            val finalError = error
            App.handler?.post {
                if (finalError != null) {
                    if (!isAdded ||
                        binding == null ||
                        dialog == null ||
                        requestGeneration != viewGeneration
                    ) {
                        return@post
                    }
                    restoring = false
                    isCancelable = true
                    showError(finalError)
                    (dialog as? AlertDialog)?.let { currentDialog ->
                        currentDialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = backupData != null
                        currentDialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                    }
                    return@post
                }
                Toast.makeText(appContext, "Backup restored successfully", Toast.LENGTH_LONG).show()
                if (isAdded) {
                    parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle())
                    dismissAllowingStateLoss()
                }
                BackupManager.applyPostRestoreEffects()
            }
        }
    }

    companion object {
        const val RESULT_KEY = "killmyapps_backup_restored"
        private const val ARG_BACKUP_URI = "backup_uri"

        @JvmStatic
        fun newInstance(backupUri: Uri): BackupPreviewDialogFragment {
            return BackupPreviewDialogFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_BACKUP_URI, backupUri.toString())
                }
            }
        }
    }
}
