package com.ludu.game.ui

import androidx.compose.ui.geometry.Offset
import com.ludu.game.engine.Board
import com.ludu.game.engine.PlayerColor
import org.junit.Assert.assertEquals
import org.junit.Test

class BoardPerspectiveTest {

    @Test
    fun `quarterTurnsToBottomRight always anchors the player's own court at BOTTOM_RIGHT`() {
        for (myColor in PlayerColor.entries) {
            val q = quarterTurnsToBottomRight(myColor)
            assertEquals(
                "Expected $myColor to appear at BOTTOM_RIGHT",
                myColor,
                courtColorAtCorner(ScreenCorner.BOTTOM_RIGHT, q),
            )
            // Opposite diagonal teammate in 2v2 always sits at TOP_LEFT
            assertEquals(
                "Expected partner ${myColor.partner} to appear at TOP_LEFT",
                myColor.partner,
                courtColorAtCorner(ScreenCorner.TOP_LEFT, q),
            )

            // Verify yard geometric center (o.col + 3, o.row + 3) rotates directly to (12f, 12f) at bottom-right
            val origin = Board.yardOrigin(myColor)
            val yardCenter = Offset(origin.col + 3f, origin.row + 3f)
            val rotatedCenter = rotateBoardOffset(yardCenter, q)
            assertEquals(12f, rotatedCenter.x, 0.001f)
            assertEquals(12f, rotatedCenter.y, 0.001f)
        }
    }
}
