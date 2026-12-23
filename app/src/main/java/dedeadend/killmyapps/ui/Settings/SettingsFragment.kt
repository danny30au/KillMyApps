package dedeadend.killmyapps.ui.Settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.RadioGroup
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import dedeadend.killmyapps.App
import dedeadend.killmyapps.databinding.FragmentSettingsBinding
import dedeadend.killmyapps.util.BackupManager
import dedeadend.killmyapps.util.CapsuleToast

class SettingsFragment : Fragment() {

    private var binding: FragmentSettingsBinding? = null
    private lateinit var settingsViewModel: SettingsViewModel

    private var trackingDelaySeekBar = false
    private var trackingTimeSeekBar = false

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            val pending = settingsViewModel.consumePendingNotificationToggle()
            if (isGranted) {
                when (pending) {
                    1 -> settingsViewModel.setScreenOffAutoKill(true)
                    2 -> settingsViewModel.setScheduledAutoKill(true)
                }
            } else {
                binding?.let { b ->
                    when (pending) {
                        1 -> b.screenOffAutoKill.isChecked = settingsViewModel.getScreenOffAutoKill().value == true
                        2 -> b.scheduledAutoKill.isChecked = settingsViewModel.getScheduledAutoKill().value == true
                    }
                }
                CapsuleToast.showInfo(
                    activity,
                    "Notification permission is required to keep the auto killer service alive"
                )
            }
        }

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(BackupManager.MIME_TYPE)) { uri ->
            if (uri == null) return@registerForActivityResult
            val appContext = requireContext().applicationContext
            (App.dbExecutorService ?: App.executorService)?.execute {
                val message = try {
                    BackupManager.writeBackup(appContext, uri)
                    "Backup saved successfully"
                } catch (e: Exception) {
                    val detail = e.message
                    if (detail == null) "Backup failed." else "Backup failed: $detail"
                }
                App.handler?.post {
                    if (isAdded) {
                        CapsuleToast.showInfo(activity, message)
                    }
                }
            }
        }

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null &&
                isAdded &&
                !parentFragmentManager.isStateSaved &&
                parentFragmentManager.findFragmentByTag("backup_preview") == null
            ) {
                BackupPreviewDialogFragment.newInstance(uri)
                    .show(parentFragmentManager, "backup_preview")
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        settingsViewModel = ViewModelProvider(this)[SettingsViewModel::class.java]
        val inflated = FragmentSettingsBinding.inflate(inflater, container, false)
        binding = inflated
        return inflated.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObservers()
        setListeners()
        parentFragmentManager.setFragmentResultListener(
            BackupPreviewDialogFragment.RESULT_KEY,
            viewLifecycleOwner
        ) { _, _ ->
            settingsViewModel.reloadSettings()
            syncAutoKillPermissionState()
        }
    }

    override fun onResume() {
        super.onResume()
        syncAutoKillPermissionState()
    }

    private fun syncAutoKillPermissionState() {
        if (!isAdded || settingsViewModel.hasPendingNotificationToggle()) return
        if (needsNotificationPermission() && settingsViewModel.disableAutoKillIfMissingPermission()) {
            CapsuleToast.showInfo(
                activity,
                "Notification permission is required to keep the auto killer service alive"
            )
        }
    }

    override fun onStop() {
        binding?.let { b ->
            b.github.animate().cancel()
            b.github.scaleX = 1f
            b.github.scaleY = 1f
            b.telegram.animate().cancel()
            b.telegram.scaleX = 1f
            b.telegram.scaleY = 1f
        }
        super.onStop()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    private fun setObservers() {
        settingsViewModel.getThemeMode().observe(viewLifecycleOwner) { mode ->
            val b = binding ?: return@observe
            when (mode) {
                0 -> checkRadioIfNeeded(b.themeSettings, b.autoTheme.id)
                1 -> checkRadioIfNeeded(b.themeSettings, b.lightTheme.id)
                2 -> checkRadioIfNeeded(b.themeSettings, b.darkTheme.id)
            }
        }
        settingsViewModel.getKillerMode().observe(viewLifecycleOwner) { mode ->
            val b = binding ?: return@observe
            when (mode) {
                1 -> checkRadioIfNeeded(b.killerModeSettings, b.rootMode.id)
                2, 3 -> checkRadioIfNeeded(b.killerModeSettings, b.shizukuPlusMode.id)
                else -> b.killerModeSettings.clearCheck()
            }
        }
        settingsViewModel.getKillLevel().observe(viewLifecycleOwner) { level ->
            val b = binding ?: return@observe
            when (level) {
                0 -> checkRadioIfNeeded(b.killLevelSettings, b.killLevelSoft.id)
                1 -> checkRadioIfNeeded(b.killLevelSettings, b.killLevelDeep.id)
                2 -> checkRadioIfNeeded(b.killLevelSettings, b.killLevelKiller.id)
            }
        }
        settingsViewModel.getListMode().observe(viewLifecycleOwner) { mode ->
            val b = binding ?: return@observe
            when (mode) {
                0 -> checkRadioIfNeeded(b.listModeSettings, b.userMode.id)
                1 -> checkRadioIfNeeded(b.listModeSettings, b.launcherMode.id)
                2 -> checkRadioIfNeeded(b.listModeSettings, b.systemMode.id)
            }
        }
        settingsViewModel.getSelectionMode().observe(viewLifecycleOwner) { mode ->
            val b = binding ?: return@observe
            when (mode) {
                0 -> checkRadioIfNeeded(b.selectionModeSettings, b.excludeMode.id)
                1 -> checkRadioIfNeeded(b.selectionModeSettings, b.includeMode.id)
            }
        }
        settingsViewModel.getHideKillMyApps().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideKillMyApps, v) }
        }
        settingsViewModel.getHideDefaultLauncher().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideDefaultLauncher, v) }
        }
        settingsViewModel.getHideDefaultAlarm().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideDefaultAlarm, v) }
        }
        settingsViewModel.getHideDefaultKeyboard().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideDefaultKeyboard, v) }
        }
        settingsViewModel.getHideDefaultDialer().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideDefaultDialer, v) }
        }
        settingsViewModel.getHideDefaultSMS().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideDefaultSms, v) }
        }
        settingsViewModel.getHideCriticalSystemApps().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.hideCriticalSystemApps, v) }
        }
        settingsViewModel.getShowAppsPkgName().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.showPkgname, v) }
        }
        settingsViewModel.getClickToAppInfo().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.clickToAppInfo, v) }
        }
        settingsViewModel.getLongClickToMenu().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.longClickToMenu, v) }
        }
        settingsViewModel.getShowScrollAnimation().observe(viewLifecycleOwner) { v ->
            binding?.let { setCheckedIfNeeded(it.showScrollAnimation, v) }
        }
        settingsViewModel.getScreenOffAutoKill().observe(viewLifecycleOwner) { enabled ->
            val b = binding ?: return@observe
            setCheckedIfNeeded(b.screenOffAutoKill, enabled)
            b.screenOffAutoKillDelayLayout.visibility = if (enabled) View.VISIBLE else View.GONE
        }
        settingsViewModel.getScreenOffAutoKillDelay().observe(viewLifecycleOwner) { delay ->
            val b = binding ?: return@observe
            if (b.screenOffAutoKillDelaySeekbar.progress != delay) {
                b.screenOffAutoKillDelaySeekbar.progress = delay
            }
            updateDelayLabel(delay)
        }
        settingsViewModel.getScheduledAutoKill().observe(viewLifecycleOwner) { enabled ->
            val b = binding ?: return@observe
            setCheckedIfNeeded(b.scheduledAutoKill, enabled)
            b.scheduledAutoKillTimeLayout.visibility = if (enabled) View.VISIBLE else View.GONE
        }
        settingsViewModel.getScheduledAutoKillTime().observe(viewLifecycleOwner) { timeSlot ->
            val b = binding ?: return@observe
            if (b.scheduledAutoKillTimeSeekbar.progress != timeSlot) {
                b.scheduledAutoKillTimeSeekbar.progress = timeSlot
            }
            updateScheduledTimeLabel(timeSlot)
        }
    }

    private fun updateDelayLabel(minutes: Int) {
        val b = binding ?: return
        b.screenOffAutoKillDelayText.text = when (minutes) {
            0 -> "Delay: Off"
            1 -> "Delay: 1 Minute"
            else -> "Delay: $minutes Minutes"
        }
    }

    private fun updateScheduledTimeLabel(timeSlot: Int) {
        val b = binding ?: return
        val hour = timeSlot / 2
        val time = StringBuilder("Around: ")
        if (hour < 10) time.append('0')
        time.append(hour).append(':').append(if (timeSlot % 2 == 0) "00" else "30")
        b.scheduledAutoKillTimeText.text = time
    }

    private fun setListeners() {
        val b = binding ?: return
        b.themeSettings.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                b.autoTheme.id -> settingsViewModel.setThemeMode(0)
                b.lightTheme.id -> settingsViewModel.setThemeMode(1)
                b.darkTheme.id -> settingsViewModel.setThemeMode(2)
            }
        }

        b.killerModeSettings.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                b.rootMode.id -> settingsViewModel.setKillerMode(1)
                b.shizukuPlusMode.id -> settingsViewModel.setKillerMode(3)
            }
        }

        b.killLevelSettings.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                b.killLevelSoft.id -> settingsViewModel.setKillLevel(0)
                b.killLevelDeep.id -> settingsViewModel.setKillLevel(1)
                b.killLevelKiller.id -> settingsViewModel.setKillLevel(2)
            }
        }

        b.listModeSettings.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                b.userMode.id -> settingsViewModel.setListMode(0)
                b.launcherMode.id -> settingsViewModel.setListMode(1)
                b.systemMode.id -> settingsViewModel.setListMode(2)
            }
        }

        b.selectionModeSettings.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                b.excludeMode.id -> settingsViewModel.setSelectionMode(0)
                b.includeMode.id -> settingsViewModel.setSelectionMode(1)
            }
        }

        b.hideKillMyApps.setOnClickListener { settingsViewModel.setHideKillMyApps(b.hideKillMyApps.isChecked) }
        b.hideDefaultLauncher.setOnClickListener { settingsViewModel.setHideDefaultLauncher(b.hideDefaultLauncher.isChecked) }
        b.hideDefaultAlarm.setOnClickListener { settingsViewModel.setHideDefaultAlarm(b.hideDefaultAlarm.isChecked) }
        b.hideDefaultKeyboard.setOnClickListener { settingsViewModel.setHideDefaultKeyboard(b.hideDefaultKeyboard.isChecked) }
        b.hideDefaultDialer.setOnClickListener { settingsViewModel.setHideDefaultDialer(b.hideDefaultDialer.isChecked) }
        b.hideDefaultSms.setOnClickListener { settingsViewModel.setHideDefaultSMS(b.hideDefaultSms.isChecked) }
        b.hideCriticalSystemApps.setOnClickListener { settingsViewModel.setHideCriticalSystemApps(b.hideCriticalSystemApps.isChecked) }
        b.showPkgname.setOnClickListener { settingsViewModel.setShowAppsPkgName(b.showPkgname.isChecked) }
        b.clickToAppInfo.setOnClickListener { settingsViewModel.setClickToAppInfo(b.clickToAppInfo.isChecked) }
        b.longClickToMenu.setOnClickListener { settingsViewModel.setLongClickToMenu(b.longClickToMenu.isChecked) }
        b.showScrollAnimation.setOnClickListener { settingsViewModel.setShowScrollAnimation(b.showScrollAnimation.isChecked) }

        b.screenOffAutoKill.setOnClickListener {
            val isChecked = b.screenOffAutoKill.isChecked
            if (isChecked && needsNotificationPermission()) {
                settingsViewModel.setPendingNotificationToggle(1)
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return@setOnClickListener
            }
            settingsViewModel.setScreenOffAutoKill(isChecked)
        }

        b.screenOffAutoKillDelaySeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    updateDelayLabel(progress)
                    if (!trackingDelaySeekBar) {
                        settingsViewModel.setScreenOffAutoKillDelay(progress)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                trackingDelaySeekBar = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                trackingDelaySeekBar = false
                settingsViewModel.setScreenOffAutoKillDelay(seekBar.progress)
            }
        })

        b.scheduledAutoKill.setOnClickListener {
            val isChecked = b.scheduledAutoKill.isChecked
            if (isChecked && needsNotificationPermission()) {
                settingsViewModel.setPendingNotificationToggle(2)
                requestNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return@setOnClickListener
            }
            settingsViewModel.setScheduledAutoKill(isChecked)
        }

        b.scheduledAutoKillTimeSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    updateScheduledTimeLabel(progress)
                    if (!trackingTimeSeekBar) {
                        settingsViewModel.setScheduledAutoKillTime(progress)
                    }
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                trackingTimeSeekBar = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                trackingTimeSeekBar = false
                settingsViewModel.setScheduledAutoKillTime(seekBar.progress)
            }
        })

        b.github.setOnClickListener { v -> openExternalLink(v, "https://github.com/dedeadend/KillMyApps/") }
        b.telegram.setOnClickListener { v -> openExternalLink(v, "https://t.me/dedeadend_projects/") }
        b.backupButton.setOnClickListener {
            try {
                createBackupLauncher.launch(BackupManager.createDefaultFileName())
            } catch (_: ActivityNotFoundException) {
                CapsuleToast.showInfo(activity, "No file picker app found")
            }
        }
        b.restoreButton.setOnClickListener {
            try {
                openBackupLauncher.launch(arrayOf(BackupManager.MIME_TYPE))
            } catch (_: ActivityNotFoundException) {
                CapsuleToast.showInfo(activity, "No file picker app found")
            }
        }
    }

    private fun needsNotificationPermission(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
    }

    private fun openExternalLink(v: View, url: String) {
        v.animate().cancel()
        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120L).withEndAction {
            v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
        }.start()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            CapsuleToast.showInfo(activity, "No browser app found to open link")
        }
    }

    companion object {
        private fun checkRadioIfNeeded(group: RadioGroup, id: Int) {
            if (group.checkedRadioButtonId != id) {
                group.check(id)
            }
        }

        private fun setCheckedIfNeeded(box: CheckBox, checked: Boolean) {
            if (box.isChecked != checked) {
                box.isChecked = checked
            }
        }
    }
}
