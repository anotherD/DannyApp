package com.walkon.app.ui.profile

import android.content.Context
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.UserProfile
import com.walkon.app.domain.model.Country
import com.walkon.app.ui.UIHelper
import com.walkon.app.util.DialogHelper
import com.walkon.app.util.PlayerAvatarHelper
import kotlinx.coroutines.launch
import java.io.File

/**
 * Registriert die System-Launcher für Galerie (Photo Picker) und Kamera (TakePicture)
 * einmalig am Activity-Lifecycle und stellt Methoden zum Starten bereit.
 */
class ProfileImagePicker(caller: ActivityResultCaller) {

    private var pendingCallback: ((Uri) -> Unit)? = null
    private var pendingCameraUri: Uri? = null
    private var pendingCameraFile: File? = null

    private val pickMediaLauncher = caller.registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val callback = pendingCallback
        pendingCallback = null
        if (uri != null) {
            callback?.invoke(uri)
        }
    }

    private val takePictureLauncher = caller.registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        val file = pendingCameraFile
        val callback = pendingCallback
        pendingCameraUri = null
        pendingCallback = null
        if (success && uri != null) {
            callback?.invoke(uri)
        } else {
            file?.delete()
            pendingCameraFile = null
        }
    }

    /**
     * Öffnet den System Photo Picker zur Bildauswahl aus der Galerie.
     */
    fun launchGallery(onImageSelected: (Uri) -> Unit) {
        pendingCallback = onImageSelected
        pickMediaLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    /**
     * Erstellt eine temporäre Kamera-Datei über den FileProvider und startet die Kamera-App.
     */
    fun launchCamera(context: Context, onImageSelected: (Uri) -> Unit) {
        cleanupLastCameraFile()
        val (uri, file) = PlayerAvatarHelper.createTempCameraUri(context)
        pendingCameraUri = uri
        pendingCameraFile = file
        pendingCallback = onImageSelected
        takePictureLauncher.launch(uri)
    }

    /**
     * Löscht eine nach der Kameraaufnahme erzeugte temporäre Datei nach Abschluss der Verarbeitung.
     */
    fun cleanupLastCameraFile() {
        pendingCameraFile?.let { file ->
            if (file.exists()) {
                file.delete()
            }
        }
        pendingCameraFile = null
    }
}

object ProfileDialogs {

    fun showProfileDialog(
        context: Context,
        anchorView: View,
        imagePicker: ProfileImagePicker,
        existingProfile: UserProfile? = null,
        onSave: suspend (name: String, playerName: String, countryCode: String, description: String, avatarPath: String?) -> SaveProfileResult,
        onSuccess: ((profileName: String) -> Unit)? = null
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_new_profile, null)
        val tvDialogTitle = dialogView.findViewById<TextView>(R.id.tvDialogTitle)
        val layoutProfileAvatarPicker = dialogView.findViewById<View>(R.id.layoutProfileAvatarPicker)
        val ivDialogProfileAvatar = dialogView.findViewById<ImageView>(R.id.ivDialogProfileAvatar)
        val pbDialogProfileAvatar = dialogView.findViewById<ProgressBar>(R.id.pbDialogProfileAvatar)
        val tvDialogProfileAvatarHint = dialogView.findViewById<TextView>(R.id.tvDialogProfileAvatarHint)
        val etProfileName = dialogView.findViewById<TextInputEditText>(R.id.etProfileName)
        val etPlayerName = dialogView.findViewById<TextInputEditText>(R.id.etPlayerName)
        val actvCountry = dialogView.findViewById<AutoCompleteTextView>(R.id.actvCountry)
        val etProfileDescription = dialogView.findViewById<TextInputEditText>(R.id.etProfileDescription)

        val isEdit = existingProfile != null
        if (isEdit) {
            tvDialogTitle?.text = context.getString(R.string.profile_edit_title)
            etProfileName.setText(existingProfile.name)
            etPlayerName.setText(existingProfile.playerName)
            etProfileDescription.setText(existingProfile.description)
        } else {
            tvDialogTitle?.text = context.getString(R.string.profiles_create_new)
        }

        var currentAvatarPath: String? = existingProfile?.avatarPath
        val newlyCreatedPaths = mutableListOf<String>()
        var isProcessingAvatar = false
        var isSaved = false

        fun updateAvatarPreview() {
            val previewName = etPlayerName.text?.toString()?.trim()
                ?.ifEmpty { existingProfile?.displayPlayerName ?: "" }
                ?: existingProfile?.displayPlayerName
                ?: ""
            UIHelper.loadPlayerPortrait(
                context = context,
                playerName = previewName,
                imageView = ivDialogProfileAvatar,
                customAvatarPath = currentAvatarPath
            )
        }

        updateAvatarPreview()

        val countries = Country.getAllCountries()
        val countryDisplayList = countries.map { "${it.flagEmoji}  ${it.displayName}" }
        val countryAdapter = ArrayAdapter(context, R.layout.item_dropdown, countryDisplayList)
        actvCountry.setAdapter(countryAdapter)
        UIHelper.setupDropdownAutoComplete(actvCountry)

        var selectedCountryCode = existingProfile?.countryCode ?: Country.DEFAULT_USER_CODE
        val countryIndex = if (isEdit) {
            countries.indexOfFirst { it.code.equals(existingProfile.countryCode, ignoreCase = true) }
        } else {
            countries.indexOfFirst { it.code.equals(Country.DEFAULT_USER_CODE, ignoreCase = true) }
        }
        if (countryIndex >= 0) {
            actvCountry.setText(countryDisplayList[countryIndex], false)
            selectedCountryCode = countries[countryIndex].code
        }

        actvCountry.setOnItemClickListener { _, _, position, _ ->
            selectedCountryCode = countries.getOrNull(position)?.code ?: Country.DEFAULT_USER_CODE
        }

        val positiveButtonText = if (isEdit) {
            context.getString(R.string.profile_edit_positive_button)
        } else {
            context.getString(R.string.profiles_create_positive_button)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(dialogView)
            .setPositiveButton(positiveButtonText, null)
            .setNegativeButton(R.string.dialog_cancel, null)
            .create()

        fun setAvatarProcessingState(processing: Boolean) {
            isProcessingAvatar = processing
            pbDialogProfileAvatar.visibility = if (processing) View.VISIBLE else View.GONE
            ivDialogProfileAvatar.alpha = if (processing) 0.4f else 1.0f
            tvDialogProfileAvatarHint.setText(
                if (processing) R.string.profile_avatar_processing else R.string.profile_avatar_hint
            )
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = !processing
        }

        fun deleteUnusedNewPath(pathToDelete: String?) {
            if (pathToDelete != null && newlyCreatedPaths.remove(pathToDelete)) {
                PlayerAvatarHelper.deleteAvatarFile(pathToDelete)
            }
        }

        fun handleSelectedImage(uri: Uri) {
            val lifecycleOwner = context as? LifecycleOwner ?: return
            setAvatarProcessingState(true)
            lifecycleOwner.lifecycleScope.launch {
                try {
                    val (newPath, backgroundRemoved) = PlayerAvatarHelper.processAndSaveAvatar(context, uri)
                    if (!dialog.isShowing && !isSaved) {
                        PlayerAvatarHelper.deleteAvatarFile(newPath)
                        return@launch
                    }
                    deleteUnusedNewPath(currentAvatarPath)
                    newlyCreatedPaths.add(newPath)
                    currentAvatarPath = newPath
                    updateAvatarPreview()
                    if (!backgroundRemoved && dialog.isShowing) {
                        UIHelper.showSnackbar(
                            dialog.window!!.decorView,
                            context.getString(R.string.profile_avatar_bg_remove_failed)
                        )
                    }
                } catch (e: Exception) {
                    context.appContainer.reportError("Profilbild verarbeiten", e)
                } finally {
                    imagePicker.cleanupLastCameraFile()
                    if (dialog.isShowing) {
                        setAvatarProcessingState(false)
                    } else {
                        isProcessingAvatar = false
                    }
                }
            }
        }

        layoutProfileAvatarPicker.setOnClickListener {
            if (isProcessingAvatar) return@setOnClickListener
            val options = mutableListOf(
                context.getString(R.string.profile_avatar_camera),
                context.getString(R.string.profile_avatar_gallery)
            )
            if (currentAvatarPath != null) {
                options.add(context.getString(R.string.profile_avatar_remove))
            }
            val title = context.getString(R.string.profile_avatar_title)
            val builder = MaterialAlertDialogBuilder(context)
                .setAdapter(UIHelper.createDialogOptionsAdapter(context, options)) { _, choiceIndex ->
                    when (choiceIndex) {
                        0 -> imagePicker.launchCamera(context) { uri -> handleSelectedImage(uri) }
                        1 -> imagePicker.launchGallery { uri -> handleSelectedImage(uri) }
                        2 -> {
                            deleteUnusedNewPath(currentAvatarPath)
                            currentAvatarPath = null
                            updateAvatarPreview()
                        }
                    }
                }
            val headerView = DialogHelper.applyCustomTitleWithClose(context, builder, title)
            val pickerDialog = builder.create()
            DialogHelper.bindDialogCloseHeader(headerView, title, pickerDialog)

            pickerDialog.show()
            DialogHelper.configureDialogWindow(pickerDialog)
        }

        dialog.setOnDismissListener {
            if (!isSaved) {
                newlyCreatedPaths.forEach { PlayerAvatarHelper.deleteAvatarFile(it) }
                newlyCreatedPaths.clear()
            }
        }

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog, isDestructive = false)
            val positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveButton?.isEnabled = !isProcessingAvatar
            positiveButton?.setOnClickListener {
                if (isProcessingAvatar) return@setOnClickListener
                val profileName = etProfileName.text.toString().trim()
                if (profileName.isEmpty()) {
                    UIHelper.showSnackbar(dialog.window!!.decorView, context.getString(R.string.profiles_create_error_empty_name), isError = true)
                } else {
                    val playerName = etPlayerName.text.toString().trim().ifEmpty { profileName }
                    val profileDescription = etProfileDescription.text.toString().trim()

                    val lifecycleOwner = context as? LifecycleOwner
                    val scope = lifecycleOwner?.lifecycleScope
                    scope?.launch {
                        positiveButton.isEnabled = false
                        val result = onSave(profileName, playerName, selectedCountryCode, profileDescription, currentAvatarPath)
                        when (result) {
                            is SaveProfileResult.Success -> {
                                isSaved = true
                                newlyCreatedPaths
                                    .filter { it != currentAvatarPath }
                                    .forEach { PlayerAvatarHelper.deleteAvatarFile(it) }
                                newlyCreatedPaths.clear()
                                val msgRes = if (isEdit) R.string.profile_updated_msg else R.string.profile_created_msg
                                dialog.dismiss()
                                UIHelper.showSnackbar(anchorView, context.getString(msgRes, result.profileName))
                                onSuccess?.invoke(result.profileName)
                            }

                            is SaveProfileResult.DuplicateName -> {
                                positiveButton.isEnabled = !isProcessingAvatar
                                UIHelper.showSnackbar(dialog.window!!.decorView, context.getString(R.string.profiles_create_error_duplicate_name, result.profileName), isError = true)
                            }

                            is SaveProfileResult.Error -> {
                                positiveButton.isEnabled = !isProcessingAvatar
                                UIHelper.showSnackbar(dialog.window!!.decorView, context.getString(R.string.profile_create_error_general, result.message), isError = true, duration = Snackbar.LENGTH_LONG)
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
