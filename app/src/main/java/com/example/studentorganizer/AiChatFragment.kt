package com.example.studentorganizer

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.studentorganizer.ai.ChatAdapter
import com.example.studentorganizer.ai.ChatViewModel
import com.example.studentorganizer.ai.ConfirmationRequest
import com.example.studentorganizer.databinding.FragmentAiChatBinding
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

/** Full-screen chat with the Student Assistant agent (Gemini). */
class AiChatFragment : Fragment(R.layout.fragment_ai_chat) {

    private var _binding: FragmentAiChatBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ChatViewModel by viewModels()
    private lateinit var adapter: ChatAdapter

    private var confirmDialog: AlertDialog? = null
    private var shownConfirmId: Long? = null
    private var dismissingForViewDestroy = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentAiChatBinding.bind(view)

        // The bottom nav is hidden on this screen, so keep the input above the keyboard / gesture bar.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.updatePadding(bottom = max(bars.bottom, ime.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_clear_chat -> {
                    viewModel.clearChat()
                    true
                }
                R.id.action_log -> {
                    showActionLogDialog()
                    true
                }
                else -> false
            }
        }

        adapter = ChatAdapter(
            onRetry = { viewModel.retry() },
            onUndo = { messageId -> viewModel.undo(messageId) }
        )
        binding.recyclerChat.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerChat.adapter = adapter

        // Suggestion chips (shown while the chat is empty).
        for (i in 0 until binding.chipSuggestions.childCount) {
            val chip = binding.chipSuggestions.getChildAt(i) as? Chip ?: continue
            chip.setOnClickListener { viewModel.send(chip.text.toString()) }
        }

        binding.etMessage.doAfterTextChanged { updateActionButton() }
        binding.etMessage.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submit()
                true
            } else false
        }
        binding.btnSend.setOnClickListener {
            if (viewModel.isLoading.value == true) {
                viewModel.stop()
            } else {
                submit()
            }
        }

        viewModel.messages.observe(viewLifecycleOwner) { list ->
            binding.layoutEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerChat.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
            adapter.submitList(list) {
                if (list.isNotEmpty()) binding.recyclerChat.scrollToPosition(list.lastIndex)
            }
        }
        viewModel.isLoading.observe(viewLifecycleOwner) { updateActionButton() }
        viewModel.pendingConfirmation.observe(viewLifecycleOwner) { request ->
            renderConfirmation(request)
        }
        updateActionButton()
    }

    private fun submit() {
        val text = binding.etMessage.text?.toString().orEmpty()
        if (text.isBlank() || viewModel.isLoading.value == true) return
        binding.etMessage.text?.clear()
        viewModel.send(text)
    }

    /** Reuses the Send button as a Stop button while the agent loop is running. */
    private fun updateActionButton() {
        val busy = viewModel.isLoading.value == true
        if (busy) {
            binding.btnSend.setIconResource(R.drawable.ic_stop)
            binding.btnSend.contentDescription = getString(R.string.ai_stop)
            binding.btnSend.isEnabled = true
        } else {
            binding.btnSend.setIconResource(R.drawable.ic_send)
            binding.btnSend.contentDescription = getString(R.string.ai_send)
            binding.btnSend.isEnabled = !binding.etMessage.text.isNullOrBlank()
        }
    }

    private fun renderConfirmation(request: ConfirmationRequest?) {
        if (request == null) {
            dismissingForViewDestroy = true
            confirmDialog?.dismiss()
            confirmDialog = null
            shownConfirmId = null
            dismissingForViewDestroy = false
            return
        }
        if (shownConfirmId == request.id && confirmDialog?.isShowing == true) return

        dismissingForViewDestroy = true
        confirmDialog?.dismiss()
        dismissingForViewDestroy = false

        shownConfirmId = request.id
        confirmDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.ai_confirm_title)
            .setMessage(request.summary)
            .setPositiveButton(R.string.ai_confirm_delete) { _, _ ->
                viewModel.resolveConfirmation(request.id, approved = true)
            }
            .setNegativeButton(R.string.ai_confirm_cancel) { _, _ ->
                viewModel.resolveConfirmation(request.id, approved = false)
            }
            .setOnCancelListener {
                if (!dismissingForViewDestroy) {
                    viewModel.resolveConfirmation(request.id, approved = false)
                }
            }
            .show()
    }

    private fun showActionLogDialog() {
        val entries = viewModel.actionLog.value.orEmpty()
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.ENGLISH)
        val body = if (entries.isEmpty()) {
            getString(R.string.ai_action_log_empty)
        } else {
            entries.joinToString("\n\n") { entry ->
                val stamp = timeFmt.format(Date(entry.timestampMillis))
                "[$stamp] ${entry.toolName}(${entry.argsSummary})\n→ ${entry.resultSummary}"
            }
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.ai_action_log_title)
            .setMessage(body)
            .setPositiveButton(R.string.ai_action_log_close, null)
            .show()
    }

    override fun onDestroyView() {
        // Dismiss without cancelling the ViewModel's deferred so rotation re-displays the dialog.
        dismissingForViewDestroy = true
        confirmDialog?.dismiss()
        confirmDialog = null
        shownConfirmId = null
        dismissingForViewDestroy = false
        super.onDestroyView()
        _binding = null
    }
}
