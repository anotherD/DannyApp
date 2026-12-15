package com.walkon.app.ui.scolia

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import com.walkon.app.R
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.MainActivity

class ScoliaBrowserActivity : BaseActivity() {

    override val allowExternalDisplayRouting: Boolean = false

    private var returnActivityClassName: String? = null
    private var returnExtras: Bundle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scolia_browser)

        returnActivityClassName = intent.getStringExtra(EXTRA_RETURN_ACTIVITY_CLASS)
        returnExtras = intent.getBundleExtra(EXTRA_RETURN_EXTRAS)

        val container: ViewGroup = findViewById(R.id.scoliaWebViewContainer)
        val webView = appContainer.scoliaWebViewManager.webView
        (webView.parent as? ViewGroup)?.removeView(webView)
        container.addView(
            webView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        appContainer.scoliaWebViewManager.ensureInitialized()

        setupToolbar(
            titleText = getString(R.string.scolia_browser),
            showBack = true,
            rootViewId = R.id.scoliaBrowserMain,
            menuResId = 0
        )

        val ivReturn = toolbar?.findViewById<ImageView>(R.id.ivToolbarReturnToWalkOn)
            ?: findViewById<ImageView>(R.id.ivToolbarReturnToWalkOn)
        ivReturn?.visibility = View.VISIBLE
        ivReturn?.setOnClickListener {
            returnToWalkOnApp()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val currentWebView = appContainer.scoliaWebViewManager.webView
                if (currentWebView.canGoBack()) {
                    currentWebView.goBack()
                } else {
                    returnToWalkOnApp()
                }
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        returnActivityClassName = intent.getStringExtra(EXTRA_RETURN_ACTIVITY_CLASS)
        returnExtras = intent.getBundleExtra(EXTRA_RETURN_EXTRAS)
    }

    override fun onPause() {
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onDestroy() {
        CookieManager.getInstance().flush()
        val container: ViewGroup? = findViewById(R.id.scoliaWebViewContainer)
        val webView = appContainer.scoliaWebViewManager.webView
        container?.removeView(webView)
        appContainer.scoliaRepository.setBrowserActive(false)
        super.onDestroy()
    }

    override fun onToolbarNavigationClicked() {
        val currentWebView = appContainer.scoliaWebViewManager.webView
        if (currentWebView.canGoBack()) {
            currentWebView.goBack()
        } else {
            returnToWalkOnApp()
        }
    }

    private fun returnToWalkOnApp() {
        val targetClass = runCatching {
            returnActivityClassName?.let { Class.forName(it) }
        }.getOrNull() ?: MainActivity::class.java

        if (com.walkon.app.ui.navigation.ExternalDisplayHelper.findExternalDisplay(this) == null) {
            if (moveTaskToBack(true)) {
                return
            }
        }

        val intent = Intent(this, targetClass).apply {
            returnExtras?.let { putExtras(it) }
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_RETURN_ACTIVITY_CLASS = "extra_return_activity_class"
        const val EXTRA_RETURN_EXTRAS = "extra_return_extras"
    }
}
