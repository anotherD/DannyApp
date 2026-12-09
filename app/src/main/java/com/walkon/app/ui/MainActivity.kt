package com.walkon.app.ui

import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.Button
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.walkon.app.R
import com.walkon.app.ui.career.CareersActivity
import com.walkon.app.ui.navigation.AppScreen

/**
 * Main activity handling navigation from the start menu.
 */
class MainActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val btnOpenScolia: Button = findViewById(R.id.btnOpenScolia)
        val btnCareers: Button = findViewById(R.id.btnCareers)

        // Start-Choreografie nur beim ersten Öffnen (nicht nach Bildschirm-Drehung) abspielen
        if (savedInstanceState == null) {
            setupWalkOnEntranceAnimation(
                buttons = listOf(btnOpenScolia, btnCareers)
            )
        }

        // Set up the toolbar for the start screen – no back button.
        setupNavigationToolbar(AppScreen.HOME, titleOverride = "", rootViewId = R.id.main)

        btnOpenScolia.setOnClickListener { openScoliaBrowser() }
        btnCareers.setOnClickListener {
            val intent = Intent(this, CareersActivity::class.java)
            startActivity(intent)
        }
    }

    /**
     * Choreografie beim App-Start:
     */
    private fun setupWalkOnEntranceAnimation(
        buttons: List<View>
    ) {
        val tvAppTitle: View = findViewById(R.id.tvAppTitle)
        val ivCardImage: View = findViewById(R.id.ivCardImage)
        val layoutSubtitle: View = findViewById(R.id.layoutSubtitle)

        tvAppTitle.post {
            val targetRotation = tvAppTitle.rotation
            val titleLoc = IntArray(2)
            tvAppTitle.getLocationOnScreen(titleLoc)
            val targetCenterY = titleLoc[1] + tvAppTitle.height / 2f
            val decorHeight = window.decorView.height.toFloat()
            val startTranslationY = decorHeight / 2f - targetCenterY

            tvAppTitle.alpha = 0f
            tvAppTitle.translationY = startTranslationY
            tvAppTitle.scaleX = INITIAL_TITLE_SCALE
            tvAppTitle.scaleY = INITIAL_TITLE_SCALE
            tvAppTitle.rotation = 0f

            ivCardImage.alpha = 0f
            ivCardImage.scaleX = INITIAL_CARD_SCALE
            ivCardImage.scaleY = INITIAL_CARD_SCALE

            layoutSubtitle.alpha = 0f
            layoutSubtitle.translationY = INITIAL_TRANSLATION_Y

            buttons.forEach { btn ->
                btn.alpha = 0f
                btn.translationY = INITIAL_TRANSLATION_Y
            }

            tvAppTitle.setLayerType(View.LAYER_TYPE_HARDWARE, null)

            // Phase 1: Title fade in at center
            tvAppTitle.animate()
                .alpha(1f)
                .setStartDelay(TITLE_FADE_IN_DELAY)
                .setDuration(TITLE_FADE_IN_DURATION)
                .start()

            // Phase 2: Move up & scale to 1f
            tvAppTitle.animate()
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(TITLE_MOVE_UP_DELAY)
                .setDuration(TITLE_MOVE_UP_DURATION)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()

            // Phase 3: Card image pop in + title wobble
            ivCardImage.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(CARD_POP_DELAY)
                .setDuration(CARD_POP_DURATION)
                .setInterpolator(OvershootInterpolator(OVERSHOOT_TENSION))
                .start()

            ObjectAnimator.ofFloat(
                tvAppTitle,
                View.ROTATION,
                0f, -7.5f, 0.5f, -5.0f, -1.8f, targetRotation
            ).apply {
                startDelay = TITLE_WOBBLE_DELAY
                duration = TITLE_WOBBLE_DURATION
                interpolator = DecelerateInterpolator()
                doOnEnd {
                    tvAppTitle.setLayerType(View.LAYER_TYPE_NONE, null)
                }
                start()
            }

            // Phase 4: Subtitle & Buttons
            layoutSubtitle.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(SUBTITLE_DELAY)
                .setDuration(SUBTITLE_DURATION)
                .setInterpolator(DecelerateInterpolator())
                .start()

            buttons.forEachIndexed { index, btn ->
                btn.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(BUTTONS_BASE_DELAY + index * BUTTONS_STAGGER_DELAY)
                    .setDuration(BUTTONS_DURATION)
                    .setInterpolator(AccelerateDecelerateInterpolator())
                    .start()
            }
        }
    }

    companion object {
        private const val INITIAL_TITLE_SCALE = 0.42f
        private const val INITIAL_CARD_SCALE = 1.28f
        private const val INITIAL_TRANSLATION_Y = 20f

        private const val TITLE_FADE_IN_DELAY = 250L
        private const val TITLE_FADE_IN_DURATION = 1000L

        private const val TITLE_MOVE_UP_DELAY = 1250L
        private const val TITLE_MOVE_UP_DURATION = 3000L

        private const val CARD_POP_DELAY = 4800L
        private const val CARD_POP_DURATION = 140L
        private const val OVERSHOOT_TENSION = 1.6f
        private const val TITLE_WOBBLE_DELAY = 4800L
        private const val TITLE_WOBBLE_DURATION = 2200L

        private const val SUBTITLE_DELAY = 6000L
        private const val SUBTITLE_DURATION = 700L

        private const val BUTTONS_BASE_DELAY = 7000L
        private const val BUTTONS_STAGGER_DELAY = 500L
        private const val BUTTONS_DURATION = 1200L
    }
}
