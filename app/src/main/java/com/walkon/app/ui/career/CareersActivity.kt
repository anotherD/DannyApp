package com.walkon.app.ui.career

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.walkon.app.R
import com.walkon.app.data.db.Career
import com.walkon.app.data.db.UserProfile
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.profile.ProfileDialogs
import com.walkon.app.ui.profile.ProfileImagePicker
import com.walkon.app.ui.profile.ProfilesViewModel
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch

class CareersActivity : BaseActivity() {

    private val viewModel: CareersViewModel by viewModels()
    private val profilesViewModel: ProfilesViewModel by viewModels()
    private val profileImagePicker = ProfileImagePicker(this)
    private lateinit var careerAdapter: CareerAdapter
    private lateinit var rvItems: RecyclerView
    private lateinit var tvEmptyList: TextView
    private lateinit var btnCreateItem: Button
    private lateinit var layoutBigCardListLoadingOverlay: View
    private var scrollToTopOnNextSubmit = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_big_card_list)

        setupNavigationToolbar(AppScreen.CAREERS, rootViewId = R.id.entityListMain)

        rvItems = findViewById(R.id.rvItems)
        tvEmptyList = findViewById(R.id.tvEmptyList)
        btnCreateItem = findViewById(R.id.btnCreateItem)
        layoutBigCardListLoadingOverlay = findViewById(R.id.layoutBigCardListLoadingOverlay)

        tvEmptyList.text = getString(R.string.careers_empty_state)
        btnCreateItem.text = getString(R.string.careers_create_new)

        rvItems.layoutManager = LinearLayoutManager(this)
        careerAdapter = CareerAdapter(
            onItemClick = { careerWithProfile ->
                val intent = Intent(this, CareerDetailActivity::class.java).apply {
                    putExtra(CareerDetailActivity.EXTRA_CAREER_ID, careerWithProfile.career.id)
                }
                startActivity(intent)
            },
            onItemLongClick = { careerWithProfile ->
                val options = arrayOf(
                    getString(R.string.career_option_edit),
                    getString(R.string.career_option_delete)
                )
                val title = getString(R.string.career_options_title)
                val builder = MaterialAlertDialogBuilder(this)
                    .setAdapter(UIHelper.createDialogOptionsAdapter(this, options)) { _, choiceIndex ->
                        when (choiceIndex) {
                            0 -> showEditCareerNameDialog(careerWithProfile.career)
                            1 -> showDeleteCareerDialog(careerWithProfile.career)
                        }
                    }
                val headerView = DialogHelper.applyCustomTitleWithClose(this, builder, title)
                val dialog = builder.create()
                DialogHelper.bindDialogCloseHeader(headerView, title, dialog)
                dialog.show()
                DialogHelper.configureDialogWindow(dialog)
            }
        )
        rvItems.adapter = careerAdapter

        btnCreateItem.setOnClickListener {
            checkProfilesAndShowNewCareerDialog()
        }

        observeCareers()
    }

    private fun observeCareers() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.careersState.collect { state ->
                    when (state) {
                        is CareersUiState.Loading -> {
                            UIHelper.bindLoadingOverlay(layoutBigCardListLoadingOverlay, isVisible = true, message = getString(R.string.loading))
                            rvItems.visibility = View.GONE
                            tvEmptyList.visibility = View.GONE
                        }
                        is CareersUiState.Success -> {
                            UIHelper.bindLoadingOverlay(layoutBigCardListLoadingOverlay, isVisible = false)
                            careerAdapter.submitList(state.careers) {
                                if (scrollToTopOnNextSubmit) {
                                    scrollToTopOnNextSubmit = false
                                    rvItems.scrollToPosition(0)
                                }
                            }
                            if (state.careers.isEmpty()) {
                                rvItems.visibility = RecyclerView.GONE
                                tvEmptyList.visibility = TextView.VISIBLE
                            } else {
                                rvItems.visibility = RecyclerView.VISIBLE
                                tvEmptyList.visibility = TextView.GONE
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkProfilesAndShowNewCareerDialog() {
        lifecycleScope.launch {
            val profiles = viewModel.getUserProfiles()
            if (profiles.isEmpty()) {
                DialogHelper.showMessageDialog(
                    context = this@CareersActivity,
                    title = getString(R.string.career_create_no_profile_title),
                    message = getString(R.string.career_create_no_profile_message),
                    positiveButtonText = getString(R.string.career_create_no_profile_button),
                    negativeButtonText = getString(R.string.dialog_cancel),
                    onPositiveClick = {
                        ProfileDialogs.showProfileDialog(
                            context = this@CareersActivity,
                            anchorView = findViewById(android.R.id.content),
                            imagePicker = profileImagePicker,
                            onSave = { name, playerName, countryCode, description, avatarPath ->
                                profilesViewModel.saveUserProfile(name, playerName, countryCode, description, avatarPath)
                            },
                            onSuccess = { _ ->
                                lifecycleScope.launch {
                                    val updatedProfiles = viewModel.getUserProfiles()
                                    if (updatedProfiles.isNotEmpty()) {
                                        showNewCareerDialog(updatedProfiles)
                                    }
                                }
                            }
                        )
                    }
                )
            } else {
                showNewCareerDialog(profiles)
            }
        }
    }

    private fun showDeleteCareerDialog(career: Career) {
        DialogHelper.showMessageDialog(
            context = this,
            title = getString(R.string.career_delete_title),
            message = getString(R.string.career_delete_message, career.name),
            positiveButtonText = getString(R.string.career_delete_confirm),
            negativeButtonText = getString(R.string.dialog_cancel),
            isDestructive = true,
            onPositiveClick = {
                lifecycleScope.launch {
                    viewModel.deleteCareer(career.id)
                    showMessage(getString(R.string.career_deleted_msg, career.name))
                }
            }
        )
    }

    private fun showNewCareerDialog(profiles: List<UserProfile>) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_new_career, null)
        val etCareerName = dialogView.findViewById<TextInputEditText>(R.id.etCareerName)
        val autoCompleteLevel = dialogView.findViewById<AutoCompleteTextView>(R.id.autoCompleteLevel)
        val btnCareerLevelInfo = dialogView.findViewById<android.widget.ImageView>(R.id.btnCareerLevelInfo)
        val levels = (Career.MIN_LEVEL..Career.MAX_LEVEL).toList()
        val levelLabels = levels.map { getString(R.string.career_level_format, it) }
        var selectedLevel = Career.MIN_LEVEL
        val levelAdapter = ArrayAdapter(this, R.layout.item_dropdown, levelLabels)
        autoCompleteLevel.setAdapter(levelAdapter)
        autoCompleteLevel.setText(levelLabels.first(), false)
        UIHelper.setupDropdownAutoComplete(autoCompleteLevel)
        autoCompleteLevel.setOnItemClickListener { _, _, position, _ ->
            selectedLevel = levels[position]
        }

        btnCareerLevelInfo.setOnClickListener {
            CareerLevelInfoDialog.show(this, selectedLevel = selectedLevel)
        }

        val autoCompleteProfile = dialogView.findViewById<AutoCompleteTextView>(R.id.autoCompleteProfile)

        var selectedProfileId: Long = profiles.firstOrNull()?.id ?: 0L
        val profileAdapter = ArrayAdapter(this, R.layout.item_dropdown, profiles.map { it.name })
        autoCompleteProfile.setAdapter(profileAdapter)
        if (profiles.isNotEmpty()) {
            autoCompleteProfile.setText(profiles[0].name, false)
        }
        UIHelper.setupDropdownAutoComplete(autoCompleteProfile)
        autoCompleteProfile.setOnItemClickListener { parent, _, position, _ ->
            val selectedName = parent.getItemAtPosition(position) as? String
            selectedProfileId = profiles.find { it.name == selectedName }?.id ?: 0L
        }

        val autoCompleteMatchDistance = dialogView.findViewById<AutoCompleteTextView>(R.id.autoCompleteMatchDistance)
        val btnMatchDistanceInfo = dialogView.findViewById<android.widget.ImageView>(R.id.btnMatchDistanceInfo)
        val cbPrefillOom = dialogView.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbPrefillOom)
        val cbShortTestSeason = dialogView.findViewById<com.google.android.material.checkbox.MaterialCheckBox>(R.id.cbShortTestSeason)

        cbShortTestSeason.visibility = if (debugMode) View.VISIBLE else View.GONE

        val matchDistancePresets = MatchDistancePreset.entries
        var selectedMatchDistancePreset = MatchDistancePreset.DEFAULT
        val presetAdapter = ArrayAdapter(this, R.layout.item_dropdown, matchDistancePresets.map { getString(it.labelResId) })
        autoCompleteMatchDistance.setAdapter(presetAdapter)
        autoCompleteMatchDistance.setText(getString(selectedMatchDistancePreset.labelResId), false)
        UIHelper.setupDropdownAutoComplete(autoCompleteMatchDistance)
        autoCompleteMatchDistance.setOnItemClickListener { _, _, position, _ ->
            selectedMatchDistancePreset = matchDistancePresets.getOrNull(position) ?: MatchDistancePreset.DEFAULT
        }

        btnMatchDistanceInfo.setOnClickListener {
            CareerDistanceInfoDialog.show(this, selectedPreset = selectedMatchDistancePreset)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.careers_create_positive_button), null)
            .setNegativeButton(R.string.dialog_cancel, null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog, isDestructive = false)
            val positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveButton?.setOnClickListener {
                val careerName = etCareerName.text.toString().trim()
                val enteredLevelText = autoCompleteLevel.text.toString().trim()
                val matchedLevelIndex = levelLabels.indexOfFirst { it.equals(enteredLevelText, ignoreCase = true) }
                if (matchedLevelIndex >= 0) {
                    selectedLevel = levels[matchedLevelIndex]
                }

                val enteredProfileName = autoCompleteProfile.text.toString().trim()
                val matchedProfile = profiles.find { it.name.equals(enteredProfileName, ignoreCase = true) }
                if (matchedProfile != null) {
                    selectedProfileId = matchedProfile.id
                }

                val enteredPresetText = autoCompleteMatchDistance.text.toString().trim()
                val matchedPreset = matchDistancePresets.find { getString(it.labelResId).equals(enteredPresetText, ignoreCase = true) }
                if (matchedPreset != null) {
                    selectedMatchDistancePreset = matchedPreset
                }

                if (careerName.isEmpty()) {
                    UIHelper.showSnackbar((dialog.window ?: return@setOnClickListener).decorView, getString(R.string.careers_create_error_empty_name), isError = true)
                } else if (matchedProfile == null || selectedProfileId <= 0L) {
                    UIHelper.showSnackbar((dialog.window ?: return@setOnClickListener).decorView, getString(R.string.careers_create_error_empty_profile), isError = true)
                } else {
                    val prefillOom = cbPrefillOom.isChecked
                    val shortTestSeason = debugMode && cbShortTestSeason.isChecked
                    val newCareer = Career(
                        name = careerName,
                        level = selectedLevel,
                        profileId = selectedProfileId,
                        matchDistancePreset = selectedMatchDistancePreset.name
                    )
                    lifecycleScope.launch {
                        scrollToTopOnNextSubmit = true
                        when (val result = viewModel.saveCareer(newCareer, prefillOom, shortTestSeason)) {
                            is SaveCareerResult.Success -> {
                                showMessage(getString(R.string.careers_career_created, result.careerName, result.level))
                                dialog.dismiss()
                            }
                            is SaveCareerResult.Error -> {
                                scrollToTopOnNextSubmit = false
                                UIHelper.showSnackbar((dialog.window ?: return@launch).decorView, result.message, isError = true, duration = Snackbar.LENGTH_LONG)
                            }
                        }
                    }
                }
            }
        }

        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    /**
     * Shows a dialog to edit the career name.
     */
    private fun showEditCareerNameDialog(career: Career) {
        val dialogView = layoutInflater.inflate(R.layout.dialog_edit_career, null)
        val etEditCareerName = dialogView.findViewById<TextInputEditText>(R.id.etEditCareerName)
        etEditCareerName.setText(career.name)
        etEditCareerName.setSelection(career.name.length)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.career_edit_title))
            .setView(dialogView)
            .setPositiveButton(getString(R.string.career_edit_positive_button), null)
            .setNegativeButton(R.string.dialog_cancel, null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog, isDestructive = false)
            val positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveButton?.setOnClickListener {
                val newName = etEditCareerName.text.toString().trim()
                if (newName.isEmpty()) {
                    UIHelper.showSnackbar((dialog.window ?: return@setOnClickListener).decorView, getString(R.string.careers_create_error_empty_name), isError = true)
                } else {
                    lifecycleScope.launch {
                        when (val result = viewModel.updateCareerName(career, newName)) {
                            is SaveCareerResult.Success -> {
                                showMessage(
                                    getString(R.string.career_updated_msg, result.careerName)
                                )
                                dialog.dismiss()
                            }
                            is SaveCareerResult.Error -> {
                                UIHelper.showSnackbar((dialog.window ?: return@launch).decorView, result.message, isError = true, duration = Snackbar.LENGTH_LONG)
                            }
                        }
                    }
                }
            }
        }

        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }
}
