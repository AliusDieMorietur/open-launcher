package com.example.openlauncher

import android.content.ActivityNotFoundException
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton

class xLauncherActivity : AppCompatActivity() {

    private lateinit var roleHelper: LauncherRoleHelper
    private lateinit var statusText: TextView
    private lateinit var currentDefaultText: TextView
    private lateinit var setDefaultButton: MaterialButton
    private lateinit var exitButton: MaterialButton
    private lateinit var exitHintText: TextView
    private var roleRequestLaunchedAtMs: Long = 0L

    private val requestRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val elapsedMs = SystemClock.elapsedRealtime() - roleRequestLaunchedAtMs
        updateLauncherState()
        // If Android silently suppressed the RoleManager prompt (returned immediately without
        // granting the role), fall back to the system Home app settings screen.
        if (result.resultCode != RESULT_OK &&
            !roleHelper.isDefaultHomeLauncher() &&
            elapsedMs < 400L
        ) {
            openHomeSettings()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_launcher)

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        roleHelper = LauncherRoleHelper(this)

        val root = findViewById<View>(R.id.launcherRoot)
        statusText = findViewById(R.id.statusText)
        currentDefaultText = findViewById(R.id.currentDefaultText)
        setDefaultButton = findViewById(R.id.setDefaultButton)
        exitButton = findViewById(R.id.exitButton)
        exitHintText = findViewById(R.id.exitHintText)

        applySystemBarInsets(root)

        setDefaultButton.setOnClickListener {
            requestDefaultLauncher()
        }

        exitButton.setOnClickListener {
            exitToSystemDefaultLauncher()
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!roleHelper.isDefaultHomeLauncher()) {
                        finish()
                    }
                    // When active as the default home launcher, pressing Back stays on Home.
                }
            }
        )

        updateLauncherState()
    }

    override fun onResume() {
        super.onResume()
        updateLauncherState()
    }

    private fun applySystemBarInsets(root: View) {
        val baseLeft = root.paddingLeft
        val baseTop = root.paddingTop
        val baseRight = root.paddingRight
        val baseBottom = root.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                baseLeft + insets.left,
                baseTop + insets.top,
                baseRight + insets.right,
                baseBottom + insets.bottom
            )
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun updateLauncherState() {
        val isDefault = roleHelper.isDefaultHomeLauncher()

        if (isDefault) {
            statusText.setText(R.string.launcher_subtitle_default)
            currentDefaultText.visibility = View.GONE
            setDefaultButton.visibility = View.GONE
            exitHintText.setText(R.string.launcher_exit_hint_default)
        } else {
            statusText.setText(R.string.launcher_subtitle_not_default)
            val currentDefaultLabel = roleHelper.getCurrentDefaultHomeLabel()
            if (currentDefaultLabel != null) {
                currentDefaultText.text = getString(
                    R.string.launcher_current_default_format,
                    currentDefaultLabel
                )
                currentDefaultText.visibility = View.VISIBLE
            } else {
                currentDefaultText.visibility = View.GONE
            }
            setDefaultButton.visibility = View.VISIBLE
            exitHintText.setText(R.string.launcher_exit_hint_preview)
        }
    }

    private fun requestDefaultLauncher() {
        val roleIntent = roleHelper.createRequestDefaultHomeIntent()
        if (roleIntent != null) {
            roleRequestLaunchedAtMs = SystemClock.elapsedRealtime()
            requestRoleLauncher.launch(roleIntent)
            return
        }
        openHomeSettings()
    }

    private fun exitToSystemDefaultLauncher() {
        if (roleHelper.isDefaultHomeLauncher()) {
            // Android requires user confirmation in system settings to switch the default Home app.
            openHomeSettings()
        } else {
            // In preview mode, return straight to the currently configured default launcher.
            startActivity(roleHelper.createDefaultHomeLaunchIntent())
            finish()
        }
    }

    private fun openHomeSettings() {
        for (intent in roleHelper.homeSettingsCandidateIntents()) {
            try {
                startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try next fallback settings screen.
            }
        }
        Toast.makeText(
            this,
            R.string.launcher_settings_unavailable,
            Toast.LENGTH_SHORT
        ).show()
    }
}
