package com.iris.localai.ui

import com.iris.localai.ui.tour.TourId
import com.iris.localai.ui.tour.TourLogic
import com.iris.localai.ui.tour.TourMode
import com.iris.localai.ui.tour.TourScreen
import com.iris.localai.ui.tour.TourSteps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** RTA 新手引導: the toolbox steps for RTA's tools, in the full tour and once on their own after an update. */
class RtaTourTest {
    private val tools = listOf(TourId.TOOL_SCAN, TourId.TOOL_DECIDE, TourId.TOOL_MUSIC, TourId.TOOL_VIDEO, TourId.TOOL_VOICE)

    @Test fun modes() {
        assertEquals(TourMode.NONE, TourLogic.mode(welcomeAccepted = false, tourDone = false, rtaToolsDone = false))
        assertEquals(TourMode.FULL, TourLogic.mode(true, tourDone = false, rtaToolsDone = false))
        assertEquals(TourMode.FULL, TourLogic.mode(true, tourDone = false, rtaToolsDone = true))   // replay from 設定
        assertEquals(TourMode.RTA_TOOLS, TourLogic.mode(true, tourDone = true, rtaToolsDone = false)) // updated from an older build
        assertEquals(TourMode.NONE, TourLogic.mode(true, tourDone = true, rtaToolsDone = true))
        assertTrue(TourLogic.steps(TourMode.NONE).isEmpty())
        assertEquals(tools, TourLogic.steps(TourMode.RTA_TOOLS).map { it.id })
    }

    @Test fun fullTourShowsTheToolsRightAfterTheDrawer() {
        val ids = TourSteps.ALL.map { it.id }
        val at = ids.indexOf(TourId.DRAWER_NAV)
        assertEquals(tools, ids.subList(at + 1, at + 1 + tools.size))
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(TourSteps.RTA_TOOLS.all { it.screen == TourScreen.TOOLBOX && !it.passThrough })
    }

    @Test fun everyToolTileIsATarget() {
        val f = File("src/main/java/com/iris/localai/ui/toolbox/ToolboxPage.kt").let { if (it.exists()) it else File("app/$it") }.readText()
        for (id in tools) assertTrue(id.name, f.contains("TourId.${id.name}"))
        val main = File("src/main/java/com/iris/localai/ui/MainActivity.kt").let { if (it.exists()) it else File("app/$it") }.readText()
        assertTrue(main.contains("TourScreen.TOOLBOX -> listOf(Route.CHAT, Route.TOOLBOX)"))
        assertTrue(main.contains("rtaTourDone = true"))
    }
}
