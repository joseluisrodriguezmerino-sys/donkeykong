package com.retrolcd.kongclimber

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Original dual-screen LCD platform game inspired by 1980s clamshell handhelds.
 * All artwork is drawn from original shapes; no Nintendo artwork or game assets
 * are included.
 */
class KongGameView(context: Context) : View(context) {
    private companion object {
        const val LOGICAL_W = 400f
        const val LOGICAL_H = 720f
        const val FRAME_MS = 16L
        const val PLAYER_MIN_X = 65f
        const val PLAYER_MAX_X = 335f
        const val PLAYER_SPEED = 4.15f
        const val CLIMB_DURATION_MS = 460f
        const val CLIMB_SNAP_RANGE = 74f
        const val TAP_WALK_STEP = 16f
        const val GRAVITY = 0.0022f
        const val JUMP_IMPULSE = -0.67f
        val LEVEL_Y = floatArrayOf(520f, 474f, 428f, 262f)
        val LCD = 0xFFC5D0A0.toInt()
        val LCD_DARK = 0xFF9EAD7D.toInt()
        val INK = 0xFF29382B.toInt()
        val INK_FAINT = 0xFF637454.toInt()
        val CASE = 0xFFE66B22.toInt()
        val CASE_LIGHT = 0xFFF18B3B.toInt()
        val CASE_DARK = 0xFF9C3F18.toInt()
        val BUTTON = 0xFFE6D6B9.toInt()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("monospace", Typeface.BOLD)
    }
    private val handler = Handler(Looper.getMainLooper())
    private val sounds = RetroSound(context)

    private var running = false
    private var lastFrameNs = 0L
    private var released = false

    private data class Barrel(
        var x: Float,
        var level: Int,
        var direction: Float,
        var speed: Float,
        var spin: Float = 0f
    )

    private val barrels = mutableListOf<Barrel>()
    private var playerX = 82f
    private var level = 0
    private var jumpOffset = 0f
    private var jumpVelocity = 0f
    private var jumpAgeMs = 0f
    private var climbFrom = -1
    private var climbTo = -1
    private var climbProgress = 0f
    private var climbX = 0f
    private var heldDirection = 0f
    // Mobile-friendly assist: pressing UP guides the rescuer to the next ladder, then climbs.
    private var autoClimbPending = false
    private var autoClimbX = 0f
    private var autoClimbLevel = -1

    private var lives = 5
    private var score = 0
    private var elapsedMs = 0f
    private var barrelSpawnMs = 5000f
    private var invulnerableMs = 0f
    private var gameOver = false
    private var won = false
    private var flashMs = 0f
    private var frame = 0

    private var craneActive = false
    private var hookX = 282f
    private var hookDirection = -1f
    private var hookPhaseMs = 0f
    private var wiresLeft = 4
    private var soundEnabled = true
    private var pauseOverlay = false
    private var lastScoreLife = 0

    private val frameTask = object : Runnable {
        override fun run() {
            if (!running) return
            val now = System.nanoTime()
            val delta = if (lastFrameNs == 0L) 16f else ((now - lastFrameNs) / 1_000_000f).coerceIn(1f, 40f)
            lastFrameNs = now
            updateGame(delta)
            invalidate()
            handler.postDelayed(this, FRAME_MS)
        }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        resetGame()
    }

    fun pauseGame() {
        running = false
        lastFrameNs = 0L
        handler.removeCallbacks(frameTask)
    }

    fun resumeGame() {
        if (!running && !released) {
            running = true
            lastFrameNs = 0L
            handler.removeCallbacks(frameTask)
            handler.post(frameTask)
        }
    }

    private fun resetGame() {
        playerX = 82f
        level = 0
        jumpOffset = 0f
        jumpVelocity = 0f
        jumpAgeMs = 0f
        climbFrom = -1
        climbTo = -1
        climbProgress = 0f
        climbX = 0f
        heldDirection = 0f
        autoClimbPending = false
        autoClimbX = 0f
        autoClimbLevel = -1
        lives = 5
        score = 0
        elapsedMs = 0f
        barrelSpawnMs = 5000f
        invulnerableMs = 0f
        gameOver = false
        won = false
        flashMs = 0f
        frame = 0
        craneActive = false
        hookX = 282f
        hookDirection = -1f
        hookPhaseMs = 0f
        wiresLeft = 4
        pauseOverlay = false
        lastScoreLife = 0
        barrels.clear()
        invalidate()
    }

    private fun updateGame(deltaMs: Float) {
        frame++
        if (gameOver || won || pauseOverlay) return
        elapsedMs += deltaMs
        flashMs = max(0f, flashMs - deltaMs)
        invulnerableMs = max(0f, invulnerableMs - deltaMs)

        if (climbFrom >= 0) {
            climbProgress += deltaMs / CLIMB_DURATION_MS
            if (climbProgress >= 1f) {
                level = climbTo
                playerX = climbX
                climbFrom = -1
                climbTo = -1
                climbProgress = 0f
                score += 10
                sounds.play(RetroSound.Effect.CLIMB)
            }
        } else {
            if (autoClimbPending) {
                // Move to the next ladder automatically when UP is tapped on a phone.
                val distance = autoClimbX - playerX
                val step = PLAYER_SPEED * 1.35f * (deltaMs / 16f)
                if (abs(distance) <= max(7f, step)) {
                    playerX = autoClimbX
                    beginClimb(autoClimbLevel, autoClimbX)
                } else {
                    val direction = if (distance < 0f) -1f else 1f
                    playerX = (playerX + direction * step)
                        .coerceIn(PLAYER_MIN_X, PLAYER_MAX_X)
                }
            } else if (heldDirection != 0f) {
                // At the marked switch, pressing LEFT starts the crane.
                if (level == 3 && heldDirection < 0f && playerX <= 105f && !craneActive && wiresLeft > 0) {
                    activateCrane()
                    heldDirection = 0f
                } else {
                    playerX = (playerX + heldDirection * PLAYER_SPEED * (deltaMs / 16f))
                        .coerceIn(PLAYER_MIN_X, PLAYER_MAX_X)
                }
            }
            if (jumpOffset < 0f || jumpVelocity < 0f) {
                jumpAgeMs += deltaMs
                jumpOffset += jumpVelocity * deltaMs
                jumpVelocity += GRAVITY * deltaMs
                if (jumpOffset >= 0f) {
                    jumpOffset = 0f
                    jumpVelocity = 0f
                    jumpAgeMs = 0f
                }
            }
        }

        if (craneActive) {
            hookPhaseMs += deltaMs
            hookX += hookDirection * 0.205f * deltaMs
            if (hookX <= 164f) {
                hookX = 164f
                hookDirection = 1f
            } else if (hookX >= 300f) {
                hookX = 300f
                hookDirection = -1f
            }
            // Catch the hook only on the far-left part of its swing and while airborne.
            if (level == 3 && jumpOffset < -32f && hookX <= 187f && abs(playerX - hookX) < 33f) {
                cutWire()
            }
        }

        barrelSpawnMs -= deltaMs
        if (barrelSpawnMs <= 0f && barrels.size < 3) {
            val ramp = (elapsedMs / 90000f).coerceAtMost(0.35f)
            barrels += Barrel(326f, 2, -1f, 1.25f + ramp)
            sounds.play(RetroSound.Effect.BARREL)
            barrelSpawnMs = (4700f - elapsedMs / 70f).coerceAtLeast(3200f)
        }

        val barrelIterator = barrels.iterator()
        while (barrelIterator.hasNext()) {
            val barrel = barrelIterator.next()
            barrel.x += barrel.direction * barrel.speed * (deltaMs / 16f)
            barrel.spin += deltaMs * 0.012f * barrel.direction
            if (barrel.direction < 0f && barrel.x < 65f) {
                if (barrel.level > 0) {
                    barrel.level -= 1
                    sounds.play(RetroSound.Effect.BARREL)
                    barrel.direction = 1f
                    barrel.x = 65f
                } else {
                    barrelIterator.remove()
                    score += 5
                }
            } else if (barrel.direction > 0f && barrel.x > 335f) {
                if (barrel.level > 0) {
                    barrel.level -= 1
                    sounds.play(RetroSound.Effect.BARREL)
                    barrel.direction = -1f
                    barrel.x = 335f
                } else {
                    barrelIterator.remove()
                    score += 5
                }
            }
        }

        if (invulnerableMs <= 0f && climbFrom < 0 && level < 3 && jumpOffset <= 0f) {
            val playerFeet = LEVEL_Y[level] + jumpOffset
            val playerTop = playerFeet - 38f
            val hit = barrels.any { barrel ->
                if (barrel.level != level || abs(barrel.x - playerX) >= 20f) {
                    false
                } else {
                    val barrelTop = LEVEL_Y[barrel.level] - 19f
                    val barrelBottom = LEVEL_Y[barrel.level] - 1f
                    val verticalOverlap = playerFeet > barrelTop && playerTop < barrelBottom
                    // Extra take-off forgiveness: a nearby barrel cannot punish the
                    // first 150 ms of a correctly timed jump.
                    val takeOffGrace = jumpAgeMs in 1f..150f && jumpVelocity < 0f && abs(barrel.x - playerX) < 36f
                    verticalOverlap && !takeOffGrace
                }
            }
            if (hit) loseLife()
        }

        // Extra rescuer every 300 points, with a maximum of five lives.
        val earnedLifeBand = score / 300
        if (earnedLifeBand > lastScoreLife && lives < 5) {
            lives++
            lastScoreLife = earnedLifeBand
            sounds.play(RetroSound.Effect.EXTRA_LIFE)
        }
        score = max(score, (elapsedMs / 2200f).toInt())
    }

    private fun loseLife() {
        lives -= 1
        flashMs = 560f
        invulnerableMs = 2300f
        playerX = 82f
        level = 0
        jumpOffset = 0f
        jumpVelocity = 0f
        jumpAgeMs = 0f
        climbFrom = -1
        climbTo = -1
        climbProgress = 0f
        autoClimbPending = false
        autoClimbLevel = -1
        craneActive = false
        heldDirection = 0f
        sounds.play(RetroSound.Effect.HIT)
        if (lives <= 0) gameOver = true
    }

    private fun jump() {
        if (gameOver || won) {
            resetGame()
            return
        }
        if (pauseOverlay) {
            pauseOverlay = false
            return
        }
        if (climbFrom < 0 && jumpOffset == 0f) {
            autoClimbPending = false
            jumpVelocity = JUMP_IMPULSE
            jumpOffset = -0.5f
            jumpAgeMs = 1f
            sounds.play(RetroSound.Effect.JUMP)
        }
    }

    private fun climb(up: Boolean) {
        if (gameOver || won || pauseOverlay || climbFrom >= 0 || jumpOffset != 0f) return
        val targetLevel = if (up) level + 1 else level - 1
        if (targetLevel !in 0..3) return
        val ladderX = when {
            up && level == 0 -> 292f
            up && level == 1 -> 106f
            up && level == 2 -> 292f
            !up && level == 3 -> 292f
            !up && level == 2 -> 106f
            else -> 292f
        }
        if (abs(playerX - ladderX) <= CLIMB_SNAP_RANGE) {
            beginClimb(targetLevel, ladderX)
        } else {
            // A single UP tap is forgiving on touch screens: walk to the correct ladder,
            // align with it and climb. Left/right movement still remains fully available.
            autoClimbPending = true
            autoClimbX = ladderX
            autoClimbLevel = targetLevel
            heldDirection = 0f
        }
    }

    private fun beginClimb(targetLevel: Int, ladderX: Float) {
        climbFrom = level
        climbTo = targetLevel
        climbProgress = 0f
        climbX = ladderX
        playerX = ladderX
        autoClimbPending = false
        autoClimbLevel = -1
        sounds.play(RetroSound.Effect.CLIMB)
    }

    private fun activateCrane() {
        if (craneActive || wiresLeft <= 0) return
        craneActive = true
        hookX = 300f
        hookDirection = -1f
        hookPhaseMs = 0f
        sounds.play(RetroSound.Effect.CRANE)
    }

    private fun cutWire() {
        if (wiresLeft <= 0) return
        wiresLeft--
        score += 50
        craneActive = false
        hookX = 282f
        jumpOffset = 0f
        jumpVelocity = 0f
        jumpAgeMs = 0f
        sounds.play(RetroSound.Effect.CUT)
        if (wiresLeft == 0) {
            won = true
            score += max(100, 500 - (elapsedMs / 1000f).toInt())
            sounds.play(RetroSound.Effect.WIN)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resumeGame()
    }

    override fun onDetachedFromWindow() {
        pauseGame()
        if (!released) {
            sounds.release()
            released = true
        }
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = min(width / LOGICAL_W, height / LOGICAL_H)
        val dx = (width - LOGICAL_W * scale) / 2f
        val dy = (height - LOGICAL_H * scale) / 2f
        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        drawConsole(canvas)
        canvas.restore()
    }

    private fun drawConsole(canvas: Canvas) {
        canvasForText = canvas
        canvas.drawColor(Color.rgb(38, 27, 21))

        // Orange clamshell body with raised moulded edges.
        fill( CASE, paint )
        canvas.drawRoundRect(RectF(9f, 8f, 391f, 710f), 32f, 32f, paint)
        fill(CASE_LIGHT, paint)
        canvas.drawRoundRect(RectF(15f, 14f, 385f, 704f), 28f, 28f, paint)
        fill(CASE, paint)
        canvas.drawRoundRect(RectF(21f, 20f, 379f, 698f), 25f, 25f, paint)
        stroke(0xFFFFB05F.toInt(), 2.5f, paint)
        canvas.drawRoundRect(RectF(17f, 16f, 383f, 702f), 28f, 28f, paint)

        drawScrew(canvas, 34f, 39f)
        drawScrew(canvas, 366f, 39f)
        drawScrew(canvas, 34f, 680f)
        drawScrew(canvas, 366f, 680f)

        // Printed title plaque.
        fill(0xFF28231E.toInt(), paint)
        canvas.drawRoundRect(RectF(116f, 28f, 284f, 58f), 14f, 14f, paint)
        text("KONG CLIMBER", 200f, 48f, 15f, 0xFFFFE6B9.toInt())
        text("DUAL SCREEN  •  ELECTRONIC GAME", 200f, 70f, 6.5f, 0xFF3B251C.toInt())

        // Upper display bezel and LCD.
        drawDisplayFrame(canvas, RectF(39f, 82f, 361f, 294f))
        drawUpperDisplay(canvas)

        // Central hinge, intentionally visible between the two LCD panels.
        fill(0xFF6D3824.toInt(), paint)
        canvas.drawRoundRect(RectF(28f, 304f, 372f, 351f), 8f, 8f, paint)
        fill(0xFFFFB56A.toInt(), paint)
        canvas.drawRect(43f, 311f, 357f, 314f, paint)
        fill(0xFF4A3429.toInt(), paint)
        canvas.drawRect(43f, 340f, 357f, 344f, paint)
        for (x in 48..352 step 7) {
            fill(0xFFD8B18A.toInt(), paint)
            canvas.drawRect(x.toFloat(), 317f, x + 3f, 337f, paint)
        }
        drawScrew(canvas, 25f, 327f)
        drawScrew(canvas, 375f, 327f)

        // Lower display.
        drawDisplayFrame(canvas, RectF(39f, 359f, 361f, 568f))
        drawLowerDisplay(canvas)

        // Branding and controls on the lower half of the clamshell.
        text("KONG  /  MULTI-SCREEN SERIES", 200f, 588f, 8f, 0xFFFFE2B6.toInt())
        drawDPad(canvas, 103f, 648f)
        drawActionButton(canvas, 300f, 646f)
        drawSmallButton(canvas, 215f, 618f, "START")
        drawSmallButton(canvas, 342f, 618f, if (soundEnabled) "SOUND ON" else "SOUND OFF")
        text("CONTROLLER", 103f, 697f, 7f, 0xFFFFE2B6.toInt())
        text("JUMP", 300f, 697f, 7f, 0xFFFFE2B6.toInt())
        text("LEFT AT SWITCH: ACTIVATE CRANE", 265f, 606f, 5.7f, 0xFF4A281B.toInt())

        if (flashMs > 0f && (frame / 4) % 2 == 0) {
            fill(0x667B251D, paint)
            canvas.drawRoundRect(RectF(48f, 94f, 352f, 555f), 5f, 5f, paint)
        }
        if (gameOver || won || pauseOverlay) drawEndOverlay(canvas)
        canvasForText = null
    }

    private fun drawDisplayFrame(canvas: Canvas, rect: RectF) {
        fill(0xFF292A25.toInt(), paint)
        canvas.drawRoundRect(rect, 13f, 13f, paint)
        fill(0xFF7C7A66.toInt(), paint)
        canvas.drawRoundRect(RectF(rect.left + 5f, rect.top + 5f, rect.right - 5f, rect.bottom - 5f), 8f, 8f, paint)
        fill(LCD_DARK, paint)
        canvas.drawRoundRect(RectF(rect.left + 9f, rect.top + 9f, rect.right - 9f, rect.bottom - 9f), 5f, 5f, paint)
        fill(LCD, paint)
        canvas.drawRoundRect(RectF(rect.left + 12f, rect.top + 12f, rect.right - 12f, rect.bottom - 12f), 4f, 4f, paint)
        // Fine LCD scan lines and a slight paper-like mottling.
        fill(0x14718A58, paint)
        var y = rect.top + 16f
        while (y < rect.bottom - 10f) {
            canvas.drawLine(rect.left + 13f, y, rect.right - 13f, y, paint)
            y += 4f
        }
    }

    private fun drawUpperDisplay(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(51f, 94f, 349f, 282f)
        fill(LCD, paint)
        canvas.drawRect(51f, 94f, 349f, 282f, paint)

        // Distant city blocks behind the construction site.
        fill(0x1F40513A, paint)
        val buildings = listOf(
            RectF(190f, 181f, 218f, 239f), RectF(222f, 164f, 250f, 239f),
            RectF(254f, 190f, 279f, 239f), RectF(285f, 171f, 314f, 239f)
        )
        buildings.forEach { canvas.drawRect(it, paint) }
        for (b in buildings) {
            var wx = b.left + 5f
            while (wx < b.right - 3f) {
                canvas.drawRect(wx, b.top + 8f, wx + 2f, b.top + 12f, paint)
                wx += 9f
            }
        }

        // Construction crane frame: lattice boom, tower and pulley trolley.
        fill(INK, paint)
        paint.strokeWidth = 3f
        canvas.drawLine(154f, 132f, 333f, 132f, paint)
        canvas.drawLine(333f, 132f, 333f, 250f, paint)
        canvas.drawLine(170f, 132f, 202f, 111f, paint)
        canvas.drawLine(202f, 111f, 333f, 111f, paint)
        for (x in 165..325 step 18) {
            canvas.drawLine(x.toFloat(), 132f, (x + 12).toFloat(), 111f, paint)
            canvas.drawLine((x + 12).toFloat(), 111f, (x + 25).toFloat(), 132f, paint)
        }
        canvas.drawLine(319f, 145f, 346f, 168f, paint)
        canvas.drawLine(346f, 168f, 346f, 249f, paint)
        paint.strokeWidth = 1f

        // Upper girder and the four breakable support links.
        drawGirder(canvas, 72f, 256f, 326f)
        for (i in 0 until 4) {
            if (i < wiresLeft) {
                val wx = 113f + i * 17f
                paint.color = INK
                paint.strokeWidth = 2f
                canvas.drawLine(wx, 246f, wx, 256f, paint)
                canvas.drawArc(RectF(wx - 4f, 252f, wx + 4f, 262f), 0f, 180f, false, paint)
                paint.strokeWidth = 1f
            } else {
                fill(INK_FAINT, paint)
                canvas.drawLine(113f + i * 17f, 252f, 119f + i * 17f, 258f, paint)
            }
        }

        drawKong(canvas, 83f, 253f)
        drawRescuee(canvas, 294f, 252f)
        drawSwitchLever(canvas, 72f, 246f)

        // Moving crane line and hook.
        if (craneActive) {
            fill(INK, paint)
            canvas.drawRect(hookX - 7f, 130f, hookX + 7f, 137f, paint)
            canvas.drawLine(hookX, 137f, hookX, 202f, paint)
            canvas.drawLine(hookX - 1f, 201f, hookX - 1f, 210f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            canvas.drawArc(RectF(hookX - 7f, 205f, hookX + 7f, 220f), 0f, 215f, false, paint)
            paint.style = Paint.Style.FILL
            paint.strokeWidth = 1f
            fill(INK, paint)
            canvas.drawCircle(hookX, 132f, 4f, paint)
        } else {
            fill(INK_FAINT, paint)
            canvas.drawLine(282f, 132f, 282f, 167f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            canvas.drawArc(RectF(276f, 161f, 288f, 174f), 0f, 210f, false, paint)
            paint.style = Paint.Style.FILL
        }

        if (level == 3 && climbFrom < 0) {
            val feet = LEVEL_Y[3] + jumpOffset
            val blink = invulnerableMs > 0f && (frame / 4) % 2 == 0
            if (!blink) drawPlayer(canvas, playerX, feet)
        } else if (climbTo == 3 && climbFrom == 2) {
            // Reappear at the top display as the rescuer emerges from the hinge.
            val p = climbProgress.coerceIn(0f, 1f)
            if (p >= 0.66f) {
                val upperP = ((p - 0.66f) / 0.34f).coerceIn(0f, 1f)
                drawPlayer(canvas, playerX, 282f - 20f * upperP)
            }
        } else if (climbFrom == 3) {
            val p = climbProgress.coerceIn(0f, 1f)
            val feet = LEVEL_Y[3] + (LEVEL_Y[2] - LEVEL_Y[3]) * p
            drawPlayer(canvas, playerX, feet)
        }

        text("CRANE  /  RESCUE PLATFORM", 200f, 105f, 7f, INK_FAINT)
        text("WIRES  ${4 - wiresLeft}/4", 80f, 122f, 7f, INK)
        text(if (craneActive) "HOOK MOVING  •  JUMP AT LEFT" else "FIND SWITCH  /  ACTIVATE CRANE", 222f, 272f, 6f, INK)
        canvas.restore()
    }

    private fun drawLowerDisplay(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(51f, 371f, 349f, 556f)
        fill(LCD, paint)
        canvas.drawRect(51f, 371f, 349f, 556f, paint)
        text("SCORE  ${score.toString().padStart(4, '0')}", 105f, 390f, 8f, INK)
        text("MEN  ${"●".repeat(lives)}", 294f, 390f, 8f, INK)
        text("DERECHA: PRIMERA ESCALERA", 200f, 407f, 5.5f, INK_FAINT)

        // Two small access ladders align across the folded hinge into the upper display.
        drawGirder(canvas, 65f, LEVEL_Y[2], 337f)
        drawGirder(canvas, 65f, LEVEL_Y[1], 337f)
        drawGirder(canvas, 65f, LEVEL_Y[0], 337f)
        drawLadder(canvas, 292f, LEVEL_Y[1], LEVEL_Y[0])
        drawLadder(canvas, 106f, LEVEL_Y[2], LEVEL_Y[1])
        drawLadder(canvas, 292f, 386f, LEVEL_Y[2])
        // The small aligned ladder segment above the hinge marks the route to the crane screen.
        fill(INK, paint)
        canvas.drawLine(284f, 278f, 284f, 263f, paint)
        canvas.drawLine(300f, 278f, 300f, 263f, paint)
        for (yy in 267..278 step 6) canvas.drawLine(284f, yy.toFloat(), 300f, yy.toFloat(), paint)
        drawArrow(canvas, 292f, 405f)

        barrels.forEach { if (it.level in 0..2) drawBarrel(canvas, it) }

        if (level < 3 && climbFrom < 0) {
            val blinking = invulnerableMs > 0f && (frame / 4) % 2 == 0
            if (!blinking) drawPlayer(canvas, playerX, LEVEL_Y[level] + jumpOffset)
        } else if (climbFrom in 0..2) {
            val p = climbProgress.coerceIn(0f, 1f)
            val fromY = LEVEL_Y[climbFrom]
            val toY = LEVEL_Y[climbTo]
            val feet = fromY + (toY - fromY) * p
            drawPlayer(canvas, playerX, feet)
        }

        text("PULSA ↑: IR A ESCALERA Y SUBIR", 200f, 548f, 6f, INK_FAINT)
        canvas.restore()
    }

    private fun drawGirder(canvas: Canvas, x1: Float, y: Float, x2: Float) {
        fill(INK, paint)
        canvas.drawRect(x1, y - 2f, x2, y + 2f, paint)
        paint.strokeWidth = 1.4f
        for (x in x1.toInt() + 4..x2.toInt() - 6 step 17) {
            canvas.drawLine(x.toFloat(), y + 3f, (x + 9).toFloat(), y + 9f, paint)
        }
        paint.strokeWidth = 1f
    }

    private fun drawLadder(canvas: Canvas, x: Float, top: Float, bottom: Float) {
        fill(INK, paint)
        paint.strokeWidth = 2.5f
        canvas.drawLine(x - 7f, top + 1f, x - 7f, bottom - 1f, paint)
        canvas.drawLine(x + 7f, top + 1f, x + 7f, bottom - 1f, paint)
        var y = top + 8f
        while (y < bottom - 5f) {
            canvas.drawLine(x - 7f, y, x + 7f, y, paint)
            y += 11f
        }
        paint.strokeWidth = 1f
    }

    private fun drawKong(canvas: Canvas, x: Float, feet: Float) {
        fill(INK, paint)
        // Heavy, blocky ape silhouette, intentionally drawn as LCD pixels.
        canvas.drawRoundRect(RectF(x - 24f, feet - 35f, x + 24f, feet - 5f), 8f, 8f, paint)
        canvas.drawCircle(x, feet - 45f, 18f, paint)
        canvas.drawRoundRect(RectF(x - 35f, feet - 29f, x - 19f, feet - 4f), 7f, 7f, paint)
        canvas.drawRoundRect(RectF(x + 19f, feet - 29f, x + 35f, feet - 4f), 7f, 7f, paint)
        fill(LCD, paint)
        canvas.drawRect(x - 10f, feet - 49f, x - 5f, feet - 43f, paint)
        canvas.drawRect(x + 5f, feet - 49f, x + 10f, feet - 43f, paint)
        canvas.drawRect(x - 6f, feet - 34f, x + 7f, feet - 30f, paint)
        fill(INK, paint)
        canvas.drawRect(x - 14f, feet - 12f, x - 5f, feet, paint)
        canvas.drawRect(x + 5f, feet - 12f, x + 14f, feet, paint)
    }

    private fun drawRescuee(canvas: Canvas, x: Float, feet: Float) {
        fill(INK, paint)
        canvas.drawCircle(x, feet - 26f, 7f, paint)
        canvas.drawRect(x - 7f, feet - 20f, x + 7f, feet - 5f, paint)
        canvas.drawRect(x - 12f, feet - 17f, x - 7f, feet - 7f, paint)
        canvas.drawRect(x + 7f, feet - 17f, x + 12f, feet - 7f, paint)
        canvas.drawRect(x - 6f, feet - 5f, x - 1f, feet, paint)
        canvas.drawRect(x + 2f, feet - 5f, x + 7f, feet, paint)
        // A little hair bow is the distinguishing rescue silhouette.
        canvas.drawCircle(x - 8f, feet - 33f, 3f, paint)
    }

    private fun drawSwitchLever(canvas: Canvas, x: Float, y: Float) {
        fill(INK, paint)
        canvas.drawRect(x - 7f, y - 4f, x + 7f, y + 2f, paint)
        canvas.drawLine(x, y - 3f, x + 7f, y - 14f, paint)
        canvas.drawCircle(x + 7f, y - 14f, 3f, paint)
    }

    private fun drawBarrel(canvas: Canvas, barrel: Barrel) {
        val y = LEVEL_Y[barrel.level] - 10f
        fill(INK, paint)
        canvas.drawCircle(barrel.x, y, 9.5f, paint)
        fill(LCD, paint)
        paint.strokeWidth = 2f
        val offset = sin(barrel.spin) * 2f
        canvas.drawLine(barrel.x - 4f + offset, y - 7f, barrel.x - 4f + offset, y + 7f, paint)
        canvas.drawLine(barrel.x + 4f - offset, y - 7f, barrel.x + 4f - offset, y + 7f, paint)
        canvas.drawLine(barrel.x - 7f, y, barrel.x + 7f, y, paint)
        paint.strokeWidth = 1f
    }

    private fun drawPlayer(canvas: Canvas, x: Float, feet: Float) {
        fill(INK, paint)
        // Cap, head, body, arms and boots; chunky shapes mimic printed LCD segments.
        canvas.drawRect(x - 11f, feet - 39f, x + 10f, feet - 34f, paint)
        canvas.drawRect(x - 7f, feet - 49f, x + 8f, feet - 35f, paint)
        canvas.drawRect(x - 10f, feet - 34f, x + 10f, feet - 16f, paint)
        canvas.drawRect(x - 8f, feet - 17f, x - 2f, feet - 3f, paint)
        canvas.drawRect(x + 3f, feet - 17f, x + 9f, feet - 3f, paint)
        canvas.drawRect(x - 15f, feet - 32f, x - 10f, feet - 18f, paint)
        canvas.drawRect(x + 10f, feet - 32f, x + 15f, feet - 18f, paint)
        fill(LCD, paint)
        canvas.drawRect(x + 2f, feet - 44f, x + 4f, feet - 42f, paint)
        canvas.drawRect(x - 5f, feet - 32f, x - 2f, feet - 21f, paint)
        canvas.drawRect(x + 3f, feet - 32f, x + 6f, feet - 21f, paint)
    }

    private fun drawArrow(canvas: Canvas, x: Float, y: Float) {
        fill(INK_FAINT, paint)
        canvas.drawLine(x, y + 8f, x, y - 4f, paint)
        canvas.drawLine(x, y - 4f, x - 4f, y + 1f, paint)
        canvas.drawLine(x, y - 4f, x + 4f, y + 1f, paint)
    }

    private fun drawDPad(canvas: Canvas, cx: Float, cy: Float) {
        fill(0xFF6E351F.toInt(), paint)
        canvas.drawRoundRect(RectF(cx - 36f, cy - 36f, cx + 36f, cy + 36f), 9f, 9f, paint)
        fill(0xFF302A24.toInt(), paint)
        canvas.drawRoundRect(RectF(cx - 31f, cy - 31f, cx + 31f, cy + 31f), 7f, 7f, paint)
        fill(0xFFD9C6A7.toInt(), paint)
        canvas.drawRoundRect(RectF(cx - 12f, cy - 31f, cx + 12f, cy + 31f), 4f, 4f, paint)
        canvas.drawRoundRect(RectF(cx - 31f, cy - 12f, cx + 31f, cy + 12f), 4f, 4f, paint)
        fill(0xFF8F8069.toInt(), paint)
        canvas.drawCircle(cx, cy, 5f, paint)
        text("▲", cx, cy - 16f, 8f, 0xFF3E382F.toInt())
        text("▼", cx, cy + 24f, 8f, 0xFF3E382F.toInt())
        text("◀", cx - 21f, cy + 4f, 8f, 0xFF3E382F.toInt())
        text("▶", cx + 21f, cy + 4f, 8f, 0xFF3E382F.toInt())
    }

    private fun drawActionButton(canvas: Canvas, cx: Float, cy: Float) {
        fill(0xFF6E351F.toInt(), paint)
        canvas.drawCircle(cx, cy + 3f, 34f, paint)
        fill(0xFF302A24.toInt(), paint)
        canvas.drawCircle(cx, cy, 31f, paint)
        fill(0xFFD9C6A7.toInt(), paint)
        canvas.drawCircle(cx, cy, 25f, paint)
        stroke(0xFF8F8069.toInt(), 1.8f, paint)
        canvas.drawCircle(cx, cy, 20f, paint)
        text("A", cx, cy + 8f, 25f, 0xFF3E382F.toInt())
    }

    private fun drawSmallButton(canvas: Canvas, x: Float, y: Float, label: String) {
        fill(0xFF5A2E1E.toInt(), paint)
        canvas.drawRoundRect(RectF(x - 27f, y - 9f, x + 27f, y + 9f), 8f, 8f, paint)
        fill(0xFF2C2923.toInt(), paint)
        canvas.drawRoundRect(RectF(x - 24f, y - 7f, x + 24f, y + 7f), 6f, 6f, paint)
        text(label, x, y + 2.5f, 5.5f, 0xFFFFE2B6.toInt())
    }

    private fun drawScrew(canvas: Canvas, x: Float, y: Float) {
        fill(0xFF5D392A.toInt(), paint)
        canvas.drawCircle(x, y, 5.2f, paint)
        fill(0xFFB88C68.toInt(), paint)
        canvas.drawCircle(x, y, 3.2f, paint)
        stroke(0xFF47372D.toInt(), 1f, paint)
        canvas.drawLine(x - 2f, y - 2f, x + 2f, y + 2f, paint)
    }

    private fun drawEndOverlay(canvas: Canvas) {
        fill(0xE6C5D0A0.toInt(), paint)
        canvas.drawRoundRect(RectF(68f, 250f, 332f, 455f), 12f, 12f, paint)
        stroke(INK, 3f, paint)
        canvas.drawRoundRect(RectF(68f, 250f, 332f, 455f), 12f, 12f, paint)
        text(if (won) "RESCUED!" else if (pauseOverlay) "PAUSED" else "GAME OVER", 200f, 314f, 23f, INK)
        text("SCORE  ${score.toString().padStart(4, '0')}", 200f, 355f, 12f, INK)
        text(if (won) "ALL FOUR WIRES CUT" else "PRESS A TO PLAY AGAIN", 200f, 398f, 9f, INK)
        text("KONG CLIMBER  /  LCD-82", 200f, 427f, 7f, INK_FAINT)
    }

    private fun fill(color: Int, target: Paint) {
        target.color = color
        target.style = Paint.Style.FILL
        target.strokeWidth = 1f
    }

    private fun stroke(color: Int, width: Float, target: Paint) {
        target.color = color
        target.style = Paint.Style.STROKE
        target.strokeWidth = width
    }

    private fun text(value: String, x: Float, y: Float, size: Float, color: Int) {
        textPaint.color = color
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = size
        canvasForText?.drawText(value, x, y, textPaint)
    }

    // Canvas reference is scoped to onDraw only, avoiding allocations for every label.
    private var canvasForText: Canvas? = null


    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val scale = min(width / LOGICAL_W, height / LOGICAL_H)
        if (scale <= 0f) return true
        val dx = (width - LOGICAL_W * scale) / 2f
        val dy = (height - LOGICAL_H * scale) / 2f
        val x = (event.x - dx) / scale
        val y = (event.y - dy) / scale

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (gameOver || won) {
                    resetGame()
                    return true
                }
                if (y > 590f && x in 60f..150f) {
                    // Four-way cross pad: left/right walk, up/down use ladders.
                    val relX = x - 103f
                    val relY = y - 648f
                    if (abs(relX) > abs(relY)) {
                        heldDirection = if (relX < 0f) -1f else 1f
                        autoClimbPending = false
                        // A short tap still moves a useful step; holding keeps walking.
                        playerX = (playerX + heldDirection * TAP_WALK_STEP)
                            .coerceIn(PLAYER_MIN_X, PLAYER_MAX_X)
                        if (heldDirection < 0f && level == 3 && playerX <= 105f) activateCrane()
                    } else {
                        heldDirection = 0f
                        if (relY < -7f) climb(true) else if (relY > 7f) climb(false)
                    }
                } else if (x in 184f..246f && y > 600f && y < 638f) {
                    pauseOverlay = !pauseOverlay
                } else if (x in 313f..375f && y > 600f && y < 638f) {
                    soundEnabled = sounds.toggleMute()
                } else if (x >= 250f && y >= 620f) {
                    jump()
                } else if (y in 500f..570f && x > 260f) {
                    jump()
                } else if (y < 295f && level == 3) {
                    if (x < 120f) activateCrane() else jump()
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_UP -> {
                heldDirection = 0f
                performClick()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (y > 590f && x in 60f..150f) {
                    val relX = x - 103f
                    val relY = y - 648f
                    heldDirection = if (abs(relX) > abs(relY)) {
                        autoClimbPending = false
                        if (relX < 0f) -1f else 1f
                    } else 0f
                }
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                autoClimbPending = false
                heldDirection = -1f
                if (level == 3 && playerX <= 105f) activateCrane()
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                autoClimbPending = false
                heldDirection = 1f
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> climb(true)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> climb(false)
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER -> jump()
            KeyEvent.KEYCODE_P -> pauseOverlay = !pauseOverlay
            else -> return super.onKeyDown(keyCode, event)
        }
        invalidate()
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_A ||
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_D) {
            heldDirection = 0f
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}
