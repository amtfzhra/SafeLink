package com.example.safelink

import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

// This holds our message data
data class Message(val senderName: String, val text: String, val isMine: Boolean, val isSos: Boolean)

class MessageAdapter(private val messageList: List<Message>) : RecyclerView.Adapter<MessageAdapter.MessageViewHolder>() {

    class MessageViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val container: LinearLayout = view.findViewById(R.id.messageContainer)
        val bubble: LinearLayout = view.findViewById(R.id.bubbleLayout)
        val tvSender: TextView = view.findViewById(R.id.tvSenderName)
        val tvText: TextView = view.findViewById(R.id.tvMessageText)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_message, parent, false)
        return MessageViewHolder(view)
    }

    override fun onBindViewHolder(holder: MessageViewHolder, position: Int) {
        val msg = messageList[position]
        holder.tvSender.text = msg.senderName
        holder.tvText.text = msg.text

        // Change colors and alignment based on who sent it and if it's an SOS
        if (msg.isMine) {
            holder.container.gravity = Gravity.END
            holder.bubble.setBackgroundColor(Color.parseColor("#0277BD")) // Blue for my messages
            holder.tvSender.visibility = View.GONE // Don't need to see my own name
        } else {
            holder.container.gravity = Gravity.START
            holder.tvSender.visibility = View.VISIBLE

            if (msg.isSos) {
                holder.bubble.setBackgroundColor(Color.parseColor("#D32F2F")) // Red for SOS
                holder.tvSender.setTextColor(Color.WHITE)
            } else {
                holder.bubble.setBackgroundColor(Color.parseColor("#263238")) // Dark grey for received
                holder.tvSender.setTextColor(Color.parseColor("#4FC3F7"))
            }
        }
    }

    override fun getItemCount() = messageList.size
}