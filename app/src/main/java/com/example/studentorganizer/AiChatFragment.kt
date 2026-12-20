package com.example.studentorganizer

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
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
import com.example.studentorganizer.databinding.FragmentAiChatBinding
import com.google.android.material.chip.Chip
import kotlin.math.max

/** Full-screen chat with the Student Assistant (Gemini). */
class AiChatFragment : Fragment(R.layout.fragment_ai_chat) {

    private var _binding: FragmentAiChatBinding? = null
    private val binding get() = _binding!!
    private val viewModel: ChatViewModel by viewModels()
    private lateinit var adapter: ChatAdapter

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
            if (item.itemId == R.id.action_clear_chat) {
                viewModel.clearChat()
                true
            } else false
        }

        adapter = ChatAdapter(onRetry = { viewModel.retry() })
        binding.recyclerChat.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerChat.adapter = adapter

        // Suggestion chips (shown while the chat is empty).
        for (i in 0 until binding.chipSuggestions.childCount) {
            val chip = binding.chipSuggestions.getChildAt(i) as? Chip ?: continue
            chip.setOnClickListener { viewModel.send(chip.text.toString()) }
        }

        binding.etMessage.doAfterTextChanged { updateSendEnabled() }
        binding.etMessage.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submit()
                true
            } else false
        }
        binding.btnSend.setOnClickListener { submit() }

        viewModel.messages.observe(viewLifecycleOwner) { list ->
            binding.layoutEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
            binding.recyclerChat.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
            adapter.submitList(list) {
                if (list.isNotEmpty()) binding.recyclerChat.scrollToPosition(list.lastIndex)
            }
        }
        viewModel.isLoading.observe(viewLifecycleOwner) { updateSendEnabled() }
        updateSendEnabled()
    }

    private fun submit() {
        val text = binding.etMessage.text?.toString().orEmpty()
        if (text.isBlank() || viewModel.isLoading.value == true) return
        binding.etMessage.text?.clear()
        viewModel.send(text)
    }

    private fun updateSendEnabled() {
        val hasText = !binding.etMessage.text.isNullOrBlank()
        binding.btnSend.isEnabled = hasText && viewModel.isLoading.value != true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
