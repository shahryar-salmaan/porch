package com.porch.app

import com.porch.app.ui.components.HeartSteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The heart jumps the same way in both apps. */
class ReactionHeartTest {
    @Test fun sameStepsAsTheWebsite() {
        val css = generateSequence(File(".").absoluteFile) { it.parentFile }.map { File(it, "src/styles.css") }.first { it.exists() && "heart-in" in it.readText() }.readText()
        val steps = css.substringAfter("@keyframes heart-in").substringBefore("\n")
        val web = Regex("""(\d+)% \{ transform: scale\(([\d.]+)\)""").findAll(steps).map { (it.groupValues[1].toInt() * 420 / 100) to it.groupValues[2].toFloat() }.toList()
        assertEquals(HeartSteps.size, web.size)
        HeartSteps.zip(web).forEach { (app, site) -> assertTrue("$app / $site", kotlin.math.abs(app.first - site.first) <= 3 && app.second == site.second) }
    }
}
