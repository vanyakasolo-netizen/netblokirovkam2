package io.github.romanvht.byedpi.activities

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import io.github.romanvht.byedpi.R
import io.github.romanvht.byedpi.data.Mode
import io.github.romanvht.byedpi.data.StrategyResult
import io.github.romanvht.byedpi.data.TestState
import io.github.romanvht.byedpi.services.ServiceManager
import io.github.romanvht.byedpi.services.TestService
import io.github.romanvht.byedpi.tgws.TgWsController
import io.github.romanvht.byedpi.utility.NetworkAdvisor
import io.github.romanvht.byedpi.utility.NetworkProfileUtils
import io.github.romanvht.byedpi.utility.NetworkType
import io.github.romanvht.byedpi.utility.ServiceTarget
import io.github.romanvht.byedpi.utility.StrategyPicker
import io.github.romanvht.byedpi.utility.YoutubeRouter
import io.github.romanvht.byedpi.utility.getPreferences
import io.github.romanvht.byedpi.utility.mode
import kotlinx.coroutines.launch

/**
 * Главный экран: выбираешь Telegram или YouTube, приложение проверяет сеть, подбирает самую быструю рабочую
 * стратегию из набора этого сервиса, включает обход и, для YouTube, ведёт в нужное приложение.
 */
class ServiceActivity : BaseActivity() {

    private lateinit var toggle: MaterialButtonToggleGroup
    private lateinit var networkText: TextView
    private lateinit var statusText: TextView
    private lateinit var resultText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var pickButton: MaterialButton
    private lateinit var openButton: MaterialButton
    private lateinit var tgProxyButton: MaterialButton
    private lateinit var onlyAppsSwitch: MaterialSwitch

    private var selecting = false
    private var sawRunning = false
    private var diagnosis: NetworkAdvisor.Diagnosis? = null
    private var openTarget: YoutubeRouter.Target = YoutubeRouter.Target.NOTHING

    private val vpnRegister = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            ServiceManager.start(this, Mode.VPN)
        } else {
            Toast.makeText(this, R.string.svc_vpn_denied, Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_service)
        setupToolbar()
        supportActionBar?.setTitle(R.string.svc_title)

        toggle = findViewById(R.id.serviceToggle)
        networkText = findViewById(R.id.networkText)
        statusText = findViewById(R.id.statusText)
        resultText = findViewById(R.id.resultText)
        progress = findViewById(R.id.progress)
        pickButton = findViewById(R.id.pickButton)
        openButton = findViewById(R.id.openButton)
        tgProxyButton = findViewById(R.id.tgProxyButton)
        onlyAppsSwitch = findViewById(R.id.onlyAppsSwitch)

        val prefs = getPreferences()
        onlyAppsSwitch.isChecked = prefs.getBoolean(ServiceTarget.PREF_ONLY_APPS, true)
        onlyAppsSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(ServiceTarget.PREF_ONLY_APPS, checked).apply()
        }

        toggle.check(if (ServiceTarget.read(this) == ServiceTarget.YOUTUBE) R.id.btnYoutube else R.id.btnTelegram)
        toggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            ServiceTarget.save(this, if (checkedId == R.id.btnYoutube) ServiceTarget.YOUTUBE else ServiceTarget.TELEGRAM)
            clearResult()
            updateTargetViews()
        }

        pickButton.setOnClickListener { onPickClicked() }
        openButton.setOnClickListener { onOpenClicked() }
        tgProxyButton.setOnClickListener { onTgProxyClicked() }
        findViewById<MaterialButton>(R.id.detailsButton).setOnClickListener {
            startActivity(Intent(this, TestActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.advancedButton).setOnClickListener {
            startActivity(Intent(this, MainActivity::class.java))
        }

        updateTargetViews()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                TestService.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNetwork()
    }

    private fun currentTarget(): ServiceTarget = ServiceTarget.read(this)

    private fun refreshNetwork() {
        val type = NetworkProfileUtils.getCurrentNetworkType(this)
        networkText.text = getString(R.string.svc_network, NetworkProfileUtils.getNetworkLabel(this, type))
    }

    private fun updateTargetViews() {
        val telegram = currentTarget() == ServiceTarget.TELEGRAM
        tgProxyButton.visibility = if (telegram) View.VISIBLE else View.GONE
        if (telegram) openButton.visibility = View.GONE
    }

    private fun clearResult() {
        if (selecting) return
        statusText.text = ""
        resultText.text = ""
        openButton.visibility = View.GONE
    }

    private fun onPickClicked() {
        if (selecting) {
            TestService.stop()
            return
        }
        if (TestService.isRunning) {
            Toast.makeText(this, R.string.test_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        selecting = true
        sawRunning = false
        pickButton.setText(R.string.svc_stop)
        openButton.visibility = View.GONE
        resultText.text = ""
        statusText.setText(R.string.svc_preparing)
        lifecycleScope.launch {
            val result = NetworkAdvisor.diagnose(this@ServiceActivity)
            if (!selecting) return@launch
            diagnosis = result
            refreshNetwork()
            if (result.whitelisted) {
                selecting = false
                pickButton.setText(R.string.svc_pick)
                statusText.setText(R.string.svc_whitelist)
                return@launch
            }
            getPreferences().edit().putBoolean(ServiceTarget.PREF_TEST_ACTIVE, true).apply()
            TestService.start(this@ServiceActivity)
        }
    }

    private fun render(state: TestState) {
        if (!selecting) return
        if (state.isRunning) {
            sawRunning = true
            val total = state.strategies.size
            progress.visibility = View.VISIBLE
            progress.max = total.coerceAtLeast(1)
            progress.progress = state.strategies.count { it.isCompleted }
            statusText.text = getString(R.string.svc_progress, state.currentStrategy, total)
        } else if (sawRunning) {
            onFinished(state)
        }
    }

    private fun onFinished(state: TestState) {
        selecting = false
        sawRunning = false
        progress.visibility = View.GONE
        pickButton.setText(R.string.svc_pick)
        getPreferences().edit().putBoolean(ServiceTarget.PREF_TEST_ACTIVE, false).apply()

        if (state.failed) {
            statusText.setText(R.string.svc_failed)
            return
        }
        val target = currentTarget()
        val network = diagnosis ?: NetworkAdvisor.Diagnosis(NetworkProfileUtils.getCurrentNetworkType(this), false)
        val best = StrategyPicker.best(state.strategies)

        if (best == null) {
            statusText.setText(R.string.svc_no_strategy)
        } else {
            applyStrategy(best, network.networkType, target)
            statusText.text = getString(R.string.svc_best, best.successPercentage, best.avgLatencyMs)
            resultText.text = topList(state.strategies)
        }

        if (target == ServiceTarget.YOUTUBE) showYoutubeRoute(network, best?.successPercentage ?: 0)
    }

    private fun topList(results: List<StrategyResult>): String {
        val top = StrategyPicker.ranked(results).take(3)
        if (top.isEmpty()) return ""
        val lines = top.mapIndexed { index, item ->
            getString(R.string.svc_top_line, index + 1, item.successPercentage, item.avgLatencyMs)
        }
        return getString(R.string.svc_top, lines.joinToString("\n"))
    }

    private fun applyStrategy(best: StrategyResult, network: NetworkType, target: ServiceTarget) {
        val prefs = getPreferences()
        NetworkProfileUtils.saveForNetworkProfile(this, best.command, commit = true, networkType = network)
        prefs.edit().apply {
            putBoolean("byedpi_enable_cmd_settings", true)
            if (onlyAppsSwitch.isChecked) {
                putString("applist_type", "whitelist")
                putStringSet("selected_apps", target.packages)
            } else {
                putString("applist_type", "disable")
            }
        }.commit()
        startBypass()
    }

    private fun startBypass() {
        when (getPreferences().mode()) {
            Mode.VPN -> {
                val prepare = VpnService.prepare(this)
                if (prepare != null) vpnRegister.launch(prepare) else ServiceManager.start(this, Mode.VPN)
            }
            Mode.Proxy -> ServiceManager.start(this, Mode.Proxy)
        }
    }

    private fun showYoutubeRoute(network: NetworkAdvisor.Diagnosis, bestPercent: Int) {
        val decision = YoutubeRouter.decide(this, network, bestPercent)
        openTarget = decision.target
        val note = when (decision.reason) {
            YoutubeRouter.Reason.GOOD_STRATEGY -> R.string.svc_route_good
            YoutubeRouter.Reason.MOBILE_PLAYER -> R.string.svc_route_mobile_player
            YoutubeRouter.Reason.WEAK_STRATEGY -> R.string.svc_route_weak
            YoutubeRouter.Reason.NO_STRATEGY -> R.string.svc_route_none
            YoutubeRouter.Reason.WHITELIST -> R.string.svc_whitelist
            YoutubeRouter.Reason.MANUAL -> null
        }
        if (note != null) {
            resultText.text = listOf(resultText.text.toString(), getString(note)).filter { it.isNotBlank() }.joinToString("\n\n")
        }
        when (decision.target) {
            YoutubeRouter.Target.ORIGINAL -> openButton.setText(R.string.svc_open_original)
            YoutubeRouter.Target.PLAYER -> openButton.setText(R.string.svc_open_player)
            YoutubeRouter.Target.NOTHING -> {
                openButton.visibility = View.GONE
                return
            }
        }
        openButton.visibility = View.VISIBLE
    }

    private fun onOpenClicked() {
        if (YoutubeRouter.open(this, openTarget)) return
        if (openTarget == YoutubeRouter.Target.PLAYER) {
            Toast.makeText(this, R.string.svc_player_missing, Toast.LENGTH_LONG).show()
            YoutubeRouter.openPlayerDownloadPage(this)
        } else {
            Toast.makeText(this, R.string.svc_app_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun onTgProxyClicked() {
        TgWsController.start(this)
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed) TgWsController.openInTelegram(this)
        }, 1500)
    }
}
