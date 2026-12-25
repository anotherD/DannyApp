package com.walkon.app.ui.profile

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.walkon.app.R
import com.walkon.app.data.db.UserProfile
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch

class ProfilesActivity : BaseActivity() {

    private val viewModel: ProfilesViewModel by viewModels()
    private val profileImagePicker = ProfileImagePicker(this)
    private lateinit var profileAdapter: ProfileAdapter
    private lateinit var rvItems: RecyclerView
    private lateinit var tvEmptyList: TextView
    private lateinit var btnCreateItem: Button
    private lateinit var layoutBigCardListLoadingOverlay: View
    private var scrollToTopOnNextSubmit = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_big_card_list)

        setupNavigationToolbar(AppScreen.PROFILES, rootViewId = R.id.entityListMain)

        rvItems = findViewById(R.id.rvItems)
        tvEmptyList = findViewById(R.id.tvEmptyList)
        btnCreateItem = findViewById(R.id.btnCreateItem)
        layoutBigCardListLoadingOverlay = findViewById(R.id.layoutBigCardListLoadingOverlay)

        tvEmptyList.text = getString(R.string.profiles_empty_state)
        btnCreateItem.text = getString(R.string.profiles_create_new)

        rvItems.layoutManager = LinearLayoutManager(this)
        profileAdapter = ProfileAdapter(
            onItemClick = { profile ->
                showEditProfileDialog(profile)
            },
            onItemLongClick = { profile ->
                val options = arrayOf(
                    getString(R.string.profile_option_edit),
                    getString(R.string.profile_option_delete)
                )
                val title = getString(R.string.profile_options_title)
                val builder = MaterialAlertDialogBuilder(this)
                    .setAdapter(UIHelper.createDialogOptionsAdapter(this, options)) { _, choiceIndex ->
                        when (choiceIndex) {
                            0 -> showEditProfileDialog(profile)
                            1 -> showDeleteProfileDialog(profile)
                        }
                    }
                val headerView = DialogHelper.applyCustomTitleWithClose(this, builder, title)
                val dialog = builder.create()
                DialogHelper.bindDialogCloseHeader(headerView, title, dialog)
                dialog.show()
                DialogHelper.configureDialogWindow(dialog)
            }
        )
        rvItems.adapter = profileAdapter

        btnCreateItem.setOnClickListener {
            showNewProfileDialog()
        }

        observeProfiles()
    }

    private fun observeProfiles() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.profilesState.collect { state ->
                    when (state) {
                        is ProfilesUiState.Loading -> {
                            UIHelper.bindLoadingOverlay(layoutBigCardListLoadingOverlay, isVisible = true, message = getString(R.string.loading))
                            rvItems.visibility = View.GONE
                            tvEmptyList.visibility = View.GONE
                        }
                        is ProfilesUiState.Success -> {
                            UIHelper.bindLoadingOverlay(layoutBigCardListLoadingOverlay, isVisible = false)
                            profileAdapter.submitList(state.profiles) {
                                if (scrollToTopOnNextSubmit) {
                                    scrollToTopOnNextSubmit = false
                                    rvItems.scrollToPosition(0)
                                }
                            }
                            if (state.profiles.isEmpty()) {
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

    private fun showDeleteProfileDialog(profile: UserProfile) {
        lifecycleScope.launch {
            val careerCount = viewModel.getCareerCountForProfile(profile.id)
            val message = if (careerCount > 0) {
                getString(R.string.profile_delete_warning_with_careers, profile.name, careerCount)
            } else {
                getString(R.string.profile_delete_message, profile.name)
            }
            DialogHelper.showMessageDialog(
                context = this@ProfilesActivity,
                title = getString(R.string.profile_delete_title),
                message = message,
                positiveButtonText = getString(R.string.profile_delete_confirm),
                negativeButtonText = getString(R.string.dialog_cancel),
                isDestructive = true,
                onPositiveClick = {
                    lifecycleScope.launch {
                        viewModel.deleteUserProfile(profile.id)
                        showMessage(getString(R.string.profile_deleted_msg, profile.name))
                    }
                }
            )
        }
    }

    private fun showNewProfileDialog() {
        ProfileDialogs.showProfileDialog(
            context = this,
            anchorView = findViewById(android.R.id.content),
            imagePicker = profileImagePicker,
            onSave = { name, playerName, countryCode, description, avatarPath ->
                scrollToTopOnNextSubmit = true
                val result = viewModel.saveUserProfile(name, playerName, countryCode, description, avatarPath)
                if (result !is SaveProfileResult.Success) {
                    scrollToTopOnNextSubmit = false
                }
                result
            }
        )
    }

    private fun showEditProfileDialog(profile: UserProfile) {
        ProfileDialogs.showProfileDialog(
            context = this,
            anchorView = findViewById(android.R.id.content),
            imagePicker = profileImagePicker,
            existingProfile = profile,
            onSave = { name, playerName, countryCode, description, avatarPath ->
                viewModel.updateUserProfile(profile, name, playerName, countryCode, description, avatarPath)
            }
        )
    }
}
