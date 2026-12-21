package com.example.studentorganizer.ai

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.studentorganizer.databinding.ItemChatAssistantBinding
import com.example.studentorganizer.databinding.ItemChatLoadingBinding
import com.example.studentorganizer.databinding.ItemChatStatusBinding
import com.example.studentorganizer.databinding.ItemChatUserBinding
import com.google.android.material.color.MaterialColors

class ChatAdapter(
    private val onRetry: () -> Unit,
    private val onUndo: (Long) -> Unit
) : ListAdapter<ChatMessage, RecyclerView.ViewHolder>(Diff) {

    override fun getItemViewType(position: Int): Int = when (getItem(position).role) {
        Role.USER -> TYPE_USER
        Role.ASSISTANT -> TYPE_ASSISTANT
        Role.LOADING -> TYPE_LOADING
        Role.STATUS -> TYPE_STATUS
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_USER -> UserHolder(ItemChatUserBinding.inflate(inflater, parent, false))
            TYPE_ASSISTANT -> AssistantHolder(ItemChatAssistantBinding.inflate(inflater, parent, false))
            TYPE_STATUS -> StatusHolder(ItemChatStatusBinding.inflate(inflater, parent, false))
            else -> LoadingHolder(ItemChatLoadingBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = getItem(position)
        when (holder) {
            is UserHolder -> holder.binding.tvUserMessage.text = message.text
            is AssistantHolder -> holder.bind(message)
            is StatusHolder -> holder.bind(message)
            else -> Unit
        }
    }

    private class UserHolder(val binding: ItemChatUserBinding) : RecyclerView.ViewHolder(binding.root)

    private class LoadingHolder(binding: ItemChatLoadingBinding) : RecyclerView.ViewHolder(binding.root)

    private inner class StatusHolder(val binding: ItemChatStatusBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(message: ChatMessage) {
            binding.tvStatus.text = message.text
            val canUndo = message.undoAction != null && !message.undoDone
            binding.btnUndo.visibility = if (canUndo) View.VISIBLE else View.GONE
            binding.btnUndo.setOnClickListener { onUndo(message.id) }
        }
    }

    private inner class AssistantHolder(val binding: ItemChatAssistantBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(message: ChatMessage) {
            val error = message.error
            val card = binding.cardAssistant
            val view = binding.tvAssistantMessage

            if (error == null) {
                view.text = SimpleMarkdown.render(message.text)
                card.setCardBackgroundColor(
                    MaterialColors.getColor(card, com.google.android.material.R.attr.colorSurfaceContainerHigh)
                )
                view.setTextColor(MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface))
                binding.btnRetry.visibility = View.GONE
            } else {
                view.text = view.context.getString(error.messageRes)
                card.setCardBackgroundColor(
                    MaterialColors.getColor(card, com.google.android.material.R.attr.colorErrorContainer)
                )
                view.setTextColor(MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnErrorContainer))
                binding.btnRetry.visibility = if (error.canRetry) View.VISIBLE else View.GONE
                binding.btnRetry.setOnClickListener { onRetry() }
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<ChatMessage>() {
        override fun areItemsTheSame(a: ChatMessage, b: ChatMessage) = a.id == b.id
        override fun areContentsTheSame(a: ChatMessage, b: ChatMessage) = a == b
    }

    private companion object {
        const val TYPE_USER = 0
        const val TYPE_ASSISTANT = 1
        const val TYPE_LOADING = 2
        const val TYPE_STATUS = 3
    }
}
