package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.Company

// The logo of the company somebody works at, beside their name (update 211): the page's own picture, a square with
// round corners, so it is never taken for a tick or a face. It comes with what people wear from the shop, so
// nothing more is asked for. The website does the same (CompanyLogo.jsx).

/** The ticks a page needs to have a team; the same in the database (`may_have_team`) and on the website. */
private val TEAM_TICKS = setOf("business", "media", "organization", "government", "official")
internal fun hasTeam(isPage: Boolean, tick: String?) = isPage && tick in TEAM_TICKS

@Composable
fun companyOf(id: String?): Company? {
    if (id.isNullOrBlank()) return null
    LaunchedEffect(id) { Looks.want(id) }
    val worn = Looks.worn.collectAsState()
    val company by remember(id) { derivedStateOf { worn.value[id]?.company } }
    return company
}

/** [onOpen]: opens the company's page, on a profile; elsewhere a touch belongs to the row it stands in. */
@Composable
internal fun CompanyLogo(c: Company, size: Dp, onOpen: ((String) -> Unit)? = null) {
    val corner = RoundedCornerShape(size * 0.24f)
    Spacer(Modifier.width(4.dp))
    Box(
        Modifier.size(size).clip(corner).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (onOpen != null) Modifier.clickable(onClickLabel = "Open ${c.name}") { onOpen(c.username) } else Modifier)
            .semantics { contentDescription = "Works at ${c.name}" },
        contentAlignment = Alignment.Center,
    ) {
        if (c.logo.isNullOrBlank()) Text(c.name.take(1).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = (size.value * 0.6f).sp, lineHeight = (size.value * 0.9f).sp, fontWeight = FontWeight.Bold))
        else coil3.compose.AsyncImage(facePicture(androidx.compose.ui.platform.LocalContext.current, c.logo, still = true), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        // a white logo on a white page still has an edge
        Box(Modifier.fillMaxSize().border(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f), corner))
    }
}
