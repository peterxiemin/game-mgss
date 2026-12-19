package com.mgss.haunteddorm.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mgss.haunteddorm.ui.design.DormTokens

internal val CoverGoldBright = Color(0xFFFFF4DE)
internal val CoverGoldMid = Color(0xFFE7C178)
internal val CoverGoldDeep = Color(0xFFAB7830)
internal val CoverGlassBg = Color(0xBA0B0814)
internal val CoverGlassBorder = Color(0x38FFFFFF)

@Composable
internal fun Lobby3DTitleLockup() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to Color(0x36E61E4D),
                    0.48f to Color(0x14AB7830),
                    1.0f to Color.Transparent,
                    center = center,
                    radius = size.width * 0.48f
                )
            )
            listOf(size.height * 0.14f, size.height * 0.88f).forEach { lineY ->
                val halfSpan = size.width * 0.34f
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, CoverGoldMid.copy(alpha = 0.82f), Color.Transparent),
                        startX = center.x - halfSpan,
                        endX = center.x + halfSpan
                    ),
                    start = Offset(center.x - halfSpan, lineY),
                    end = Offset(center.x + halfSpan, lineY),
                    strokeWidth = 2.2f
                )
                val diamond = Path().apply {
                    moveTo(center.x, lineY - 5f)
                    lineTo(center.x + 6f, lineY)
                    lineTo(center.x, lineY + 5f)
                    lineTo(center.x - 6f, lineY)
                    close()
                }
                drawPath(diamond, color = Color(0xFFFF4D6D))
            }
        }
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "猛 鬼 宿 舍",
                color = Color(0xFF1F030A),
                fontSize = 36.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 6.sp,
                modifier = Modifier.offset(x = 2.dp, y = 3.dp)
            )
            Text(
                text = "猛 鬼 宿 舍",
                style = TextStyle(
                    brush = Brush.verticalGradient(
                        listOf(CoverGoldBright, CoverGoldMid, CoverGoldDeep)
                    ),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 6.sp,
                    shadow = Shadow(color = Color(0x99E61E4D), offset = Offset(0f, 0f), blurRadius = 18f)
                )
            )
        }
    }
}

@Composable
internal fun LobbySideActionBadge(
    @DrawableRes iconRes: Int,
    label: String,
    subTag: String,
    rimColor: Color,
    showRedDot: Boolean,
    cropPortrait: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Surface(
                modifier = Modifier.size(52.dp),
                shape = CircleShape,
                color = CoverGlassBg,
                border = BorderStroke(1.6.dp, rimColor.copy(alpha = 0.88f)),
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(iconRes),
                        contentDescription = label,
                        contentScale = if (cropPortrait) ContentScale.Crop else ContentScale.Fit,
                        modifier = if (cropPortrait) Modifier.fillMaxSize().padding(3.dp) else Modifier.size(37.dp)
                    )
                }
            }
            if (showRedDot) {
                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF405F))
                        .border(1.4.dp, Color.White, CircleShape)
                )
            } else {
                Surface(
                    color = rimColor,
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.offset(x = 3.dp, y = (-2).dp)
                ) {
                    Text(
                        text = subTag,
                        style = TextStyle(
                            color = Color(0xFF0A0812),
                            fontSize = 8.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = TextStyle(
                color = Color(0xFFEAE5F2),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 5f)
            )
        )
    }
}

@Composable
internal fun LobbyAvatarChoiceSlot(
    @DrawableRes drawableRes: Int,
    label: String,
    ringColor: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    tag: String? = null,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Box {
            val shape = RoundedCornerShape(DormTokens.RadiusMd)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            if (selected) listOf(ringColor.copy(alpha = 0.28f), Color(0xFF151020))
                            else listOf(Color(0xFF1B1528), Color(0xFF0F0B18))
                        )
                    )
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) ringColor else ringColor.copy(alpha = 0.36f),
                        shape = shape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(3.dp)
                )
            }
            if (tag != null) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp),
                    color = Color(0xFFE61E4D),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(0.8.dp, CoverGoldMid)
                ) {
                    Text(
                        text = tag,
                        color = Color(0xFFFFF8EC),
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            color = if (selected) ringColor else DormTokens.TextSecondary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
