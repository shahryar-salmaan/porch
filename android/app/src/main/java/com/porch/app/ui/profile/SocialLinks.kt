package com.porch.app.ui.profile

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

private val BY_NAME = setOf("Instagram", "TikTok", "X", "Threads", "GitHub", "Telegram", "Behance", "Facebook", "YouTube")
private val NOT_A_NAME = setOf("share", "p", "reel", "reels", "explore", "stories", "people", "groups", "pages", "profile.php", "story.php", "watch", "photo", "events", "search", "home", "intent", "i", "s", "login")

/** Someone's name on that site, "@ann" from "https://www.instagram.com/ann/?igsh=1", or null when the address doesn't say it. The website's `linkHandle` does the same. */
internal fun linkHandle(url: String): String? {
    val parts = url.substringBefore('?').substringBefore('#').substringAfter("://").split('/').drop(1).filter { it.isNotBlank() }
    val site = linkName(url)
    val name = when {
        site == "Snapchat" && parts.size == 2 && parts[0] == "add" -> parts[1]
        site == "LinkedIn" && parts.size == 2 && parts[0] == "in" -> parts[1]
        site in BY_NAME && parts.size == 1 && (site != "YouTube" || parts[0].startsWith("@")) -> parts[0]
        else -> return null
    }.removePrefix("@")
    return if (name.lowercase() in NOT_A_NAME || !Regex("[A-Za-z0-9._-]{2,40}").matches(name)) null else "@$name"
}

/** What each link is called: the name on that site, else the site; two of the same get a number ("Facebook", "Facebook 2"). The same link twice counts once. */
internal fun linkLabels(links: List<String>): List<Pair<String, String>> {
    val seen = HashMap<String, Int>()
    return links.filter { it.isNotBlank() }.distinctBy { it.trimEnd('/') }.map { url ->
        val base = linkHandle(url) ?: linkName(url)
        val n = (seen[linkName(url) + base] ?: 0) + 1
        seen[linkName(url) + base] = n
        url to if (n > 1) "$base $n" else base
    }
}

private fun siteIcon(site: String) = when (site) {
    "Instagram" -> PorchIcons.SiteInstagram; "Facebook" -> PorchIcons.SiteFacebook; "YouTube" -> PorchIcons.SiteYouTube
    "TikTok" -> PorchIcons.SiteTikTok; "X" -> PorchIcons.SiteX; else -> PorchIcons.Link
}

/** Social links side by side: the site's sign and the name there, instead of a row of cut-off addresses each. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SocialLinks(links: List<String>) {
    val context = LocalContext.current
    FlowRow(Modifier.padding(top = Space.sm, bottom = Space.xs), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        linkLabels(links).forEach { (url, label) ->
            val site = linkName(url)
            Row(Modifier.height(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(onClickLabel = "Open $site") { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
                .padding(start = 11.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(siteIcon(site), if (label.startsWith("@")) site else null, Modifier.size(18.dp))
                Text(label, Modifier.padding(start = 8.dp).widthIn(max = 230.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
