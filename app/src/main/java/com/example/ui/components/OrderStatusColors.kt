package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.model.OrderStatus

/** Item 37: one shared status colour scheme for student + admin order cards. */
data class OrderStatusColors(
    val cardContainer: Color,
    val border: Color,
    val chipContainer: Color,
    val chipContent: Color,
)

@Composable
fun orderStatusColors(status: OrderStatus): OrderStatusColors {
    val accent = when (status) {
        OrderStatus.APPROVED -> Color(0xFF2E7D32) // green
        OrderStatus.PENDING_REVIEW -> Color(0xFFF9A825) // amber
        OrderStatus.AWAITING_PAYMENT -> Color(0xFFEF6C00) // orange
        OrderStatus.REJECTED -> Color(0xFFC62828) // red
        OrderStatus.CANCELLED -> Color(0xFF616161) // grey
    }
    val chipContent = when (status) {
        OrderStatus.PENDING_REVIEW -> Color(0xFF7A5200)
        OrderStatus.AWAITING_PAYMENT -> Color(0xFF8D3B00)
        else -> accent
    }
    return OrderStatusColors(
        cardContainer = accent.copy(alpha = 0.08f),
        border = accent.copy(alpha = 0.55f),
        chipContainer = accent.copy(alpha = 0.18f),
        chipContent = chipContent,
    )
}
