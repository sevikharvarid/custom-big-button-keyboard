package com.example.custombigbuttonkeyboard

import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.inputmethodservice.Keyboard
import android.inputmethodservice.KeyboardView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputConnection
import android.widget.Toast
import androidx.annotation.RequiresApi


class CustomKeyboardApp : InputMethodService(), KeyboardView.OnKeyboardActionListener {

    // Caps Lock states
    private var isCapsLocked = false // Continuous uppercase (double tap)
    private var isCapsNextLetter = false // Single uppercase for next letter only
    private var isFirstLetter = true // First letter should be uppercase by default
    
    private var inputView: KeyboardView? = null
    private var isAlt = false // Untuk toggle ALT
    
    // Track current keyboard mode: 0 = letters, 1 = numbers, 2 = special characters
    private var currentKeyboardMode = 0

    private lateinit var defaultKeyboard: Keyboard
    private lateinit var altKeyboard: Keyboard
    private lateinit var specialKeyboard: Keyboard

    // Tambahkan variabel berikut untuk mendukung fungsi tekan lama
    private val handler = Handler(Looper.getMainLooper())
    private var isLongPressing = false
    
    // For double-tap detection on Caps Lock
    private var lastCapsPressTime = 0L
    private val doubleTapTimeout = 500L // 500ms for double tap detection

    override fun onCreateInputView(): View {
        inputView = layoutInflater.inflate(R.layout.keyboard_layout, null) as KeyboardView
        
        // Always start with letter keyboard (default)
        val keyboard = Keyboard(this, R.xml.custom_keypad)

        // Inisialisasi keyboard default dan alternatif
        defaultKeyboard = Keyboard(this, R.xml.custom_keypad)
        altKeyboard = Keyboard(this, R.xml.custom_keypad_numbers)
        specialKeyboard = Keyboard(this, R.xml.custom_keypad_special)

        // Reset keyboard mode to letters
        currentKeyboardMode = 0
        isAlt = false

        inputView?.apply {
            this.keyboard = keyboard
            setOnKeyboardActionListener(this@CustomKeyboardApp)
        }

        // Reset caps states - first letter should be uppercase
        isCapsLocked = false
        isCapsNextLetter = false
        isFirstLetter = true
        
        // Update keyboard labels to show uppercase for first letter
        updateKeyboardLabels(true)
        
        return inputView ?: throw IllegalStateException("KeyboardView failed to initialize")
    }
    
    override fun onStartInputView(editorInfo: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        // Always reset to letter keyboard when keyboard is shown
        if (inputView != null) {
            currentKeyboardMode = 0
            isAlt = false
            inputView?.keyboard = defaultKeyboard
            
            // Reset caps states - first letter should be uppercase
            isCapsLocked = false
            isCapsNextLetter = false
            isFirstLetter = true
            updateKeyboardLabels(true)
            inputView?.invalidateAllKeys()
        }
    }

    override fun onPress(primaryCode: Int) {
        if (primaryCode == -4) {
            // Saat tombol Del ditekan, mulai proses tekan lama
            isLongPressing = true
            handler.postDelayed(object : Runnable {
                override fun run() {
                    if (isLongPressing) {
                        deleteOneCharacter(currentInputConnection)
                        handler.postDelayed(this, 100) // Hapus karakter setiap 100 ms
                    }
                }
            }, 300) // Mulai proses tekan lama setelah 300 ms
        }
    }

    override fun onRelease(primaryCode: Int) {
        if (primaryCode == -4) {
            // Hentikan proses tekan lama saat tombol dilepas
            isLongPressing = false
        }
    }

    private fun deleteOneCharacter(inputConnection: InputConnection?) {
        inputConnection?.let {
            it.deleteSurroundingText(1, 0) // Hapus satu karakter sebelum kursor
        }
    }

    private fun updateKeyboardLabels(showUppercase: Boolean) {
        inputView?.keyboard?.keys?.forEach { key ->
            if (key.codes.isNotEmpty() && (key.codes[0] in 65..90 || key.codes[0] in 97..122)) {
                // Update label to show uppercase or lowercase
                key.label = if (showUppercase) {
                    key.label?.toString()?.uppercase()
                } else {
                    key.label?.toString()?.lowercase()
                }
            }
        }
        inputView?.invalidateAllKeys()
    }
    
    private fun handleCapsLock() {
        val currentTime = System.currentTimeMillis()
        val timeSinceLastPress = currentTime - lastCapsPressTime
        
        if (timeSinceLastPress < doubleTapTimeout && timeSinceLastPress > 0) {
            // Double tap detected - toggle caps lock
            isCapsLocked = !isCapsLocked
            isCapsNextLetter = false
            isFirstLetter = false
            updateKeyboardLabels(isCapsLocked)
        } else {
            // Single tap
            if (isCapsLocked) {
                // If already locked, unlock it
                isCapsLocked = false
                isCapsNextLetter = false
                isFirstLetter = false
                updateKeyboardLabels(false)
            } else if (isCapsNextLetter) {
                // If next letter mode is active, toggle it off immediately
                isCapsNextLetter = false
                isFirstLetter = false
                updateKeyboardLabels(false)
            } else {
                // Enable for next letter only
                isCapsNextLetter = true
                isFirstLetter = false
                updateKeyboardLabels(true)
            }
        }
        
        lastCapsPressTime = currentTime
    }
    
    private fun shouldUseUppercase(): Boolean {
        return isCapsLocked || isCapsNextLetter || isFirstLetter
    }
    
    private fun handleLetterInput(primaryCode: Int, inputConnection: InputConnection) {
        val shouldUppercase = shouldUseUppercase()
        val code = if (shouldUppercase) {
            primaryCode.toChar().uppercaseChar()
        } else {
            primaryCode.toChar().lowercaseChar()
        }
        
        inputConnection.commitText(code.toString(), 1)
        
        // After typing a letter:
        if (isFirstLetter) {
            isFirstLetter = false
            updateKeyboardLabels(false)
        } else if (isCapsNextLetter) {
            // Single tap caps - disable after one letter
            isCapsNextLetter = false
            updateKeyboardLabels(false)
        }
        // If isCapsLocked, it stays locked until double-tapped again
    }

    @RequiresApi(Build.VERSION_CODES.N)
    override fun onKey(primaryCode: Int, keyCodes: IntArray?) {
        val inputConnection: InputConnection = currentInputConnection ?: return

        when (primaryCode) {
            -1 -> { // CAPSLOCK
                handleCapsLock()
            }

            -6 -> {
                // ALT key - cycle through keyboards: letters -> numbers -> special -> letters
                when (currentKeyboardMode) {
                    0 -> { // Currently on letters, switch to numbers
                        currentKeyboardMode = 1
                        inputView?.keyboard = altKeyboard
                    }
                    1 -> { // Currently on numbers, switch to special
                        currentKeyboardMode = 2
                        inputView?.keyboard = specialKeyboard
                    }
                    2 -> { // Currently on special, switch back to letters
                        currentKeyboardMode = 0
                        inputView?.keyboard = defaultKeyboard
                        // Reset caps states when returning to letters
                        isCapsLocked = false
                        isCapsNextLetter = false
                        isFirstLetter = true
                        updateKeyboardLabels(true)
                    }
                }
                inputView?.invalidateAllKeys()
            }

            -2 -> { // Switch to numbers (from letters or special)
                currentKeyboardMode = 1
                val keyboardView = inputView as? KeyboardView
                keyboardView?.keyboard = altKeyboard
                keyboardView?.invalidateAllKeys()
            }

            -22 -> { // Switch back to letters (from numbers or special)
                currentKeyboardMode = 0
                val keyboardView = inputView as? KeyboardView
                keyboardView?.keyboard = defaultKeyboard
            // Reset caps states when returning to letters
            isCapsLocked = false
            isCapsNextLetter = false
            isFirstLetter = true
            updateKeyboardLabels(true)
            keyboardView?.invalidateAllKeys()
            }
            
            -23 -> { // Switch to special characters (from numbers)
                currentKeyboardMode = 2
                val keyboardView = inputView as? KeyboardView
                keyboardView?.keyboard = specialKeyboard
                keyboardView?.invalidateAllKeys()
            }

            -3 -> { // Tombol Setting
                try {

                    val intent = Intent(android.provider.Settings.ACTION_HARD_KEYBOARD_SETTINGS)
//                    val intent = Intent(android.provider.Settings.ACTION_INPUT_METHOD_SUBTYPE_SETTINGS)
//                    val intent = Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                } catch (e: Exception) {
                    Log.e("CustomKeyboardApp", "Error membuka pengaturan keyboard: ${e.message}")
                    Toast.makeText(this, "Tidak dapat membuka pengaturan keyboard.", Toast.LENGTH_SHORT).show()
                }
            }

            10 -> { // Enter
                if (inputConnection != null) {
                    inputConnection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER))
                    inputConnection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER))
                } else {
                    inputConnection.commitText("\n", 1) // Tambahkan newline jika event gagal
                }
            }

            32 -> { // Spasi
                inputConnection.commitText(" ", 1)
            }

            -4 -> { // Backspace (DEL) - Menghapus semua teks
                deleteOneCharacter(inputConnection)
//                val textBeforeCursor = inputConnection.getTextBeforeCursor(Int.MAX_VALUE, 0)
//                val textAfterCursor = inputConnection.getTextAfterCursor(Int.MAX_VALUE, 0)
//
//                val lengthBefore = textBeforeCursor?.length ?: 0
//                val lengthAfter = textAfterCursor?.length ?: 0
//
//                // Hapus semua teks
//                inputConnection.deleteSurroundingText(lengthBefore, lengthAfter)
            }

            999 -> {
                // Kirim kode KeyEvent ACTION_DOWN dan ACTION_UP untuk Enter
                val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)
                currentInputConnection.sendKeyEvent(event)
            }

            else -> {
                // Handle letter input with new caps logic
                if (currentKeyboardMode == 0 && primaryCode in 97..122) {
                    // Letter input on letter keyboard
                    handleLetterInput(primaryCode, inputConnection)
                } else {
                    // Number, special character, or other input
                    val code = primaryCode.toChar()
                    inputConnection.commitText(code.toString(), 1)
                }
            }
        }
    }

    override fun onText(text: CharSequence?) {
        // Do nothing
    }

    override fun swipeLeft() {
        // Do nothing
    }

    override fun swipeRight() {
        // Do nothing
    }

    override fun swipeDown() {
        // Do nothing
    }

    override fun swipeUp() {
        // Do nothing
    }

    private fun toggleAlt() {
        isAlt = !isAlt
        inputView?.keyboard = if (isAlt) altKeyboard else defaultKeyboard
        inputView?.invalidateAllKeys()
    }


}
