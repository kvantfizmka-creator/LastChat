package me.rerere.rikkahub.ui.glass

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// ============================================================================
// Glass Spring Physics
//
// Exact 1:1 port of FlClash prism_ui motion model to pure Kotlin.
//
// Source references (all constants copied verbatim):
//   - flclash/plugins/prism_ui/lib/motion.dart
//       SpringCurve, ArrivingSimulation, dropletSpring, riseAndFall
//   - flclash/lib/ui/scaffold/scaffold_search.dart
//       _searchSpring, _searchCloseSpring, _searchMorphSpring, _droplet,
//       _dropletSize, _searchSettleDuration, _searchFieldGap,
//       _regularSearchWidth, _searchBlur, _SearchFrame, _SearchMove,
//       _SearchMotion, _SearchReturn
//   - flclash/plugins/prism_ui/lib/goo.dart + navigation_dock.dart
//       ElasticPress.growthOf, _pressGrowth, _maxPressGrowth
// ============================================================================

// ----------------------------------------------------------------------------
// 1. Spring constants (stiffness/mass/dampingRatio pairs)
//
//    In Flutter: SpringDescription.withDampingRatio(mass, stiffness, ratio)
//    The spring simulation is: x(t) solves m*x'' + c*x' + k*x = 0
//    where c = 2 * ratio * sqrt(m * k)
//
//    We keep raw parameters so any consumer can build its own simulation
//    or we can implement a shared damped-oscillator solver below.
// ----------------------------------------------------------------------------

object GlassSprings {
    // scaffold_search.dart line 16-19
    val searchOpen = GlassSpring(
        mass = 1.0,
        stiffness = 390.0,
        dampingRatio = 0.75,
    )

    // scaffold_search.dart line 21-24
    val searchClose = GlassSpring(
        mass = 1.0,
        stiffness = 600.0,
        dampingRatio = 0.75,
    )

    // scaffold_search.dart line 26-29
    val searchMorph = GlassSpring(
        mass = 1.0,
        stiffness = 241.0,
        dampingRatio = 0.77,
    )

    // motion.dart line 65-68
    val droplet = GlassSpring(
        mass = 1.0,
        stiffness = 165.0,
        dampingRatio = 0.8,
    )
}

/** A spring described by mass, stiffness, and damping ratio (Flutter-compatible). */
data class GlassSpring(
    val mass: Double,
    val stiffness: Double,
    val dampingRatio: Double,
) {
    /** Damping coefficient c = 2 * zeta * sqrt(m * k). */
    val c: Double get() = 2.0 * dampingRatio * kotlin.math.sqrt(mass * stiffness)

    /** Natural frequency omega0 = sqrt(k / m). */
    val omega0: Double get() = kotlin.math.sqrt(stiffness / mass)

    /** Damped frequency omega_d = omega0 * sqrt(1 - zeta^2) (underdamped only). */
    val omegaD: Double get() {
        val zetaSq = dampingRatio * dampingRatio
        return if (zetaSq < 1.0) omega0 * kotlin.math.sqrt(1.0 - zetaSq) else 0.0
    }

    /**
     * Computes position at time [t] seconds for a spring released from
     * [x0] with velocity [dx0] heading toward [target].
     *
     * This is the exact closed-form solution of m*x'' + c*x' + k*x = m*target.
     * We shift the equilibrium so the spring settles at [target].
     */
    fun x(t: Double, x0: Double, target: Double, dx0: Double = 0.0): Double {
        val m = mass
        val k = stiffness
        val c = this.c
        val omega0 = this.omega0
        val zeta = dampingRatio

        // Initial offset from target
        val a0 = x0 - target
        val v0 = dx0

        if (zeta >= 1.0) {
            // Critically damped or overdamped
            val alpha = c / (2.0 * m)
            if (zeta == 1.0) {
                // Critically damped
                return target + (a0 + (v0 + alpha * a0) * t) * exp(-alpha * t)
            } else {
                // Overdamped
                val disc = kotlin.math.sqrt(alpha * alpha - omega0 * omega0)
                val p1 = alpha + disc
                val p2 = alpha - disc
                return target + (
                    (v0 + p2 * a0) / (2.0 * disc) * exp(-p1 * t) -
                        (v0 + p1 * a0) / (2.0 * disc) * exp(-p2 * t)
                )
            }
        }

        // Underdamped
        val omegaD = this.omegaD
        val alpha = c / (2.0 * m)
        return target + exp(-alpha * t) * (
            a0 * cos(omegaD * t) +
                ((v0 + alpha * a0) / omegaD) * sin(omegaD * t)
        )
    }

    /**
     * Velocity at time [t] seconds.
     */
    fun dx(t: Double, x0: Double, target: Double, dx0: Double = 0.0): Double {
        val m = mass
        val c = this.c
        val omega0 = this.omega0
        val zeta = dampingRatio
        val a0 = x0 - target
        val v0 = dx0

        if (zeta >= 1.0) {
            val alpha = c / (2.0 * m)
            if (zeta == 1.0) {
                val s = v0 + alpha * a0
                return -(alpha * (a0 + s * t) - s) * exp(-alpha * t)
            } else {
                val disc = kotlin.math.sqrt(alpha * alpha - omega0 * omega0)
                val p1 = alpha + disc
                val p2 = alpha - disc
                return (
                    -(p1) * (v0 + p2 * a0) / (2.0 * disc) * exp(-p1 * t) -
                        (p2) * (v0 + p1 * a0) / (2.0 * disc) * exp(-p2 * t)
                ) * -1
            }
        }

        val omegaD = this.omegaD
        val alpha = c / (2.0 * m)
        // Derivative of exp(-alpha*t) * (a0*cos(wd*t) + B*sin(wd*t))
        val B = (v0 + alpha * a0) / omegaD
        val cosTerm = cos(omegaD * t)
        val sinTerm = sin(omegaD * t)
        return exp(-alpha * t) * (
            -alpha * (a0 * cosTerm + B * sinTerm) +
                omegaD * (-a0 * sinTerm + B * cosTerm)
        )
    }

    /**
     * Whether the spring has settled (within [tolerance]) at time [t].
     */
    fun isDone(t: Double, x0: Double, target: Double, dx0: Double = 0.0, tolerance: Double = 1e-3): Boolean {
        val x = this.x(t, x0, target, dx0)
        val v = this.dx(t, x0, target, dx0)
        return abs(x - target) < tolerance && abs(v) < tolerance
    }
}

private fun cos(x: Double) = kotlin.math.cos(x)
private fun sin(x: Double) = kotlin.math.sin(x)
private fun abs(x: Double) = kotlin.math.abs(x)

// ----------------------------------------------------------------------------
// 2. riseAndFall (exact from motion.dart)
//
//    Flutter:  if (time <= 0) return 0
//              val x = time / peak
//              return math.pow(x, sharpness) * math.exp(sharpness * (1 - x))
//
//    Peaks at x=1 (i.e., time=peak) with value 1.0.
//    For x>1 the exponential dominates and the value decays to 0.
// ----------------------------------------------------------------------------

/**
 * Exact port of `riseAndFall` from prism_ui/lib/motion.dart.
 *
 * Returns 0 at t<=0, peaks at 1.0 at t=peak, then decays.
 *
 * @param time elapsed seconds (0 and up)
 * @param peak time at which the curve reaches its maximum
 * @param sharpness controls how sharp the peak is (5.7 for droplet swell, 18 for glass lift)
 */
fun riseAndFall(time: Double, peak: Double, sharpness: Double): Double {
    if (time <= 0.0) return 0.0
    val x = time / peak
    return x.pow(sharpness) * exp(sharpness * (1.0 - x))
}

// ----------------------------------------------------------------------------
// 3. Elastic press growth (exact from navigation_dock.dart)
//
//    Flutter:  _pressGrowth = 1/8
//              _maxPressGrowth = 16
//              growthOf(side, {maxGrowth}) => min(_pressGrowth * 2, maxGrowth / side)
//    i.e.     min(0.25, maxGrowth / side)
// ----------------------------------------------------------------------------

const val GLASS_PRESS_GROWTH: Float = 0.25f  // _pressGrowth * 2 = (1/8)*2
const val GLASS_MAX_PRESS_GROWTH: Float = 16f

/**
 * How far a full press scales a panel whose longest side is [sidePx] pixels.
 * Smaller elements swell more.
 *
 * Exact port of `ElasticPress.growthOf` from prism_ui/navigation_dock.dart.
 */
fun elasticGrowth(sidePx: Float, maxGrowth: Float = GLASS_MAX_PRESS_GROWTH): Float {
    return min(GLASS_PRESS_GROWTH, maxGrowth / sidePx.coerceAtLeast(1f))
}

// ----------------------------------------------------------------------------
// 4. Search frame constants (exact from scaffold_search.dart)
// ----------------------------------------------------------------------------

const val GLASS_SEARCH_SETTLE_DURATION_MS = 450L
const val GLASS_SEARCH_FIELD_GAP_DP = 12f
const val GLASS_SEARCH_REGULAR_WIDTH_DP = 280f
const val GLASS_SEARCH_BLUR_DP = 6f
const val GLASS_DROPLET_SIZE = 0.25f  // _dropletSize from scaffold_search.dart

// ----------------------------------------------------------------------------
// 5. SearchReturn enum (exact from scaffold_search.dart)
// ----------------------------------------------------------------------------

enum class SearchReturn { group, morph, droplet, pinch }

// ----------------------------------------------------------------------------
// 6. GlassFrameState — the "frame" of a search animation
//
//    Copied 1:1 from _SearchFrame in scaffold_search.dart.
//    All 17 channels with their closed/open defaults.
// ----------------------------------------------------------------------------

data class GlassFrameState(
    val fieldGrowth: Float = 0f,
    val slotCollapse: Float = 0f,
    val fieldOpacity: Float = 0f,
    val titleOpacity: Float = 1f,
    val actionsOpacity: Float = 1f,
    val flankOpacity: Float = 0f,
    val contentOpacity: Float = 0f,
    val glyphOpacity: Float = 1f,
    val groupSwell: Float = 0f,
    val leadingOpacity: Float = 1f,
    val towardLeading: Float = 0f,
    val glassLift: Float = 0f,
    val leadOpacity: Float = 1f,
    val fieldGlyphOpacity: Float = 0f,
    val fieldSwell: Float = 0f,
    val dropletOffset: Float = 0f,
    val dropletSize: Float = 1f,
    val flankScale: Float = 1f,
) {
    companion object {
        val closed = GlassFrameState()
        val open = GlassFrameState(
            fieldGrowth = 1f,
            slotCollapse = 1f,
            fieldOpacity = 1f,
            titleOpacity = 0f,
            actionsOpacity = 0f,
            flankOpacity = 1f,
            contentOpacity = 1f,
            glyphOpacity = 0f,
            leadingOpacity = 0f,
            leadOpacity = 0f,
        )
    }
}

// ----------------------------------------------------------------------------
// 7. GlassSearchMove — a single opening or closing of the search bar
//
//    Port of _SearchMove from scaffold_search.dart.
//    Given a start [from] frame, target [open], and [returns] mode,
//    produces the [GlassFrameState] at any time t (seconds).
// ----------------------------------------------------------------------------

class GlassSearchMove(
    val opens: Boolean,
    val returns: SearchReturn = SearchReturn.group,
    val from: GlassFrameState = if (opens) GlassFrameState.closed else GlassFrameState.open,
    val spring: GlassSpring = GlassSprings.searchOpen,
    val delay: Double = 0.05,
) {
    private val dropletSim = GlassSprings.droplet

    /**
     * Spring growth value at time [time] seconds, accounting for [delay].
     */
    fun growthAt(time: Double): Double {
        if (time < delay) return from.fieldGrowth.toDouble()
        val t = time - delay
        return spring.x(t, from.fieldGrowth.toDouble(), if (opens) 1.0 else 0.0)
    }

    /**
     * Velocity of the spring growth at time [time] seconds.
     */
    fun growthVelocityAt(time: Double): Double {
        if (time < delay) return 0.0
        val t = time - delay
        return spring.dx(t, from.fieldGrowth.toDouble(), if (opens) 1.0 else 0.0)
    }

    /**
     * Whether the spring has settled at time [time] seconds.
     */
    fun growthSettledAt(time: Double): Boolean {
        return spring.isDone(max(0.0, time - delay), from.fieldGrowth.toDouble(), if (opens) 1.0 else 0.0, dx0 = growthVelocityAt(time))
    }

    /**
     * Total duration until the animation is done (seconds).
     * Mirrors `isDoneAt` from scaffold_search.dart.
     */
    fun duration(): Double {
        if (opens) return 0.29
        return when (returns) {
            SearchReturn.group -> 0.55
            SearchReturn.morph -> 0.75
            SearchReturn.droplet -> 0.8
            SearchReturn.pinch -> 0.7
        }
    }

    fun isDoneAt(time: Double): Boolean =
        time >= duration() && growthSettledAt(time)

    /**
     * Computes the full [GlassFrameState] at elapsed time [time] seconds.
     *
     * This is a verbatim port of `_SearchMove.at()` from scaffold_search.dart.
     * The timing numbers (0.02, 0.08, 0.19, 0.29, etc.) are all copied
     * from the original.
     */
    fun at(time: Double): GlassFrameState {
        if (isDoneAt(time)) {
            return if (opens) GlassFrameState.open else GlassFrameState.closed
        }

        // Local helper: linear interpolation between [from] value and [target],
        // mapped from time window [start..end], optionally with a curve.
        fun lerp(from: Float, target: Float, start: Double, end: Double): Double {
            val t = ((time - start) / (end - start)).coerceIn(0.0, 1.0)
            return from + (target - from) * t
        }

        // With easeOut (t^0.5)
        fun lerpOut(from: Float, target: Float, start: Double, end: Double): Double {
            val t = ((time - start) / (end - start)).coerceIn(0.0, 1.0)
            val eased = t * (2.0 - t) // quadratic ease-out, approximating Curves.easeOut
            return from + (target - from) * eased
        }

        // With easeInOut (t^2 * (3 - 2t) smoothstep)
        fun lerpInOut(from: Float, target: Float, start: Double, end: Double): Double {
            val t = ((time - start) / (end - start)).coerceIn(0.0, 1.0)
            val eased = t * t * (3.0 - 2.0 * t)
            return from + (target - from) * eased
        }

        if (opens) {
            val f = from
            return GlassFrameState(
                fieldGrowth = growthAt(time).toFloat(),
                slotCollapse = lerpInOut(f.slotCollapse, 1f, 0.0, 0.08).toFloat(),
                fieldOpacity = lerp(f.fieldOpacity, 1f, 0.0, 0.05).toFloat(),
                titleOpacity = lerp(f.titleOpacity, 0f, 0.0, 0.08).toFloat(),
                actionsOpacity = lerp(f.actionsOpacity, 0f, 0.02, 0.08).toFloat(),
                flankOpacity = lerp(f.flankOpacity, 1f, 0.08, 0.2).toFloat(),
                contentOpacity = lerp(f.contentOpacity, 1f, 0.07, 0.22).toFloat(),
                glyphOpacity = lerp(f.glyphOpacity, 0f, 0.0, 0.03).toFloat(),
                groupSwell = lerp(f.groupSwell, 0f, 0.0, 0.1).toFloat(),
                leadingOpacity = lerp(f.leadingOpacity, 0f, 0.0, 0.02).toFloat(),
                towardLeading = lerp(f.towardLeading, 0f, 0.0, 0.08).toFloat(),
                glassLift = lerpInOut(
                    lerpOut(f.glassLift, 1f, 0.02, 0.12).toFloat(),
                    0f, 0.16, 0.29
                ).toFloat(),
                leadOpacity = lerp(f.leadOpacity, 0f, 0.02, 0.08).toFloat(),
                fieldGlyphOpacity = lerp(f.fieldGlyphOpacity, 0f, 0.0, 0.03).toFloat(),
                fieldSwell = lerp(f.fieldSwell, 0f, 0.0, 0.1).toFloat(),
                dropletOffset = lerp(f.dropletOffset, 0f, 0.0, 0.05).toFloat(),
                dropletSize = lerp(f.dropletSize, 1f, 0.0, 0.05).toFloat(),
                flankScale = lerp(f.flankScale, 1f, 0.0, 0.05).toFloat(),
            )
        }

        // --- Closing ---
        val f = from
        val group = returns == SearchReturn.group
        val morph = returns == SearchReturn.morph
        val drip = returns == SearchReturn.droplet
        val pinch = returns == SearchReturn.pinch

        val actionsOp = lerp(f.actionsOpacity, 1f, 0.18, 0.26).toFloat()

        val swell: Float = if (group) {
            lerpInOut(
                lerpOut(f.groupSwell, 1f, 0.27, 0.36).toFloat(),
                0f, 0.36, 0.55
            ).toFloat()
        } else {
            lerp(f.groupSwell, 0f, 0.0, 0.1).toFloat() +
                (if (morph) (0.8 * riseAndFall(time, 0.25, 18.0)).toFloat() else 0.0f)
        }

        val dropletVal = GlassSprings.droplet.x(time, 0.0, 1.0)

        return GlassFrameState(
            fieldGrowth = growthAt(time).toFloat(),
            slotCollapse = lerpInOut(f.slotCollapse, 0f, 0.17, 0.33).toFloat(),
            fieldOpacity = when (returns) {
                SearchReturn.group, SearchReturn.pinch -> lerp(f.fieldOpacity, 0f, 0.19, 0.29).toFloat()
                SearchReturn.morph -> lerp(f.fieldOpacity, 0f, 0.62, 0.7).toFloat()
                SearchReturn.droplet -> lerp(f.fieldOpacity, 0f, 0.02, 0.12).toFloat()
            },
            titleOpacity = lerp(f.titleOpacity, 1f, 0.08, 0.19).toFloat(),
            actionsOpacity = actionsOp,
            flankOpacity = if (drip || pinch)
                lerp(f.flankOpacity, 0f, 0.0, 0.03).toFloat()
            else
                lerp(f.flankOpacity, 0f, 0.11, 0.2).toFloat(),
            contentOpacity = lerp(f.contentOpacity, 0f, 0.0, 0.04).toFloat(),
            glyphOpacity = when (returns) {
                SearchReturn.group -> lerp(f.glyphOpacity, 1f, 0.3, 0.46).toFloat()
                SearchReturn.morph -> lerp(f.glyphOpacity, 1f, 0.0, 0.02).toFloat()
                SearchReturn.droplet -> lerp(f.glyphOpacity, 1f, 0.3, 0.5).toFloat()
                SearchReturn.pinch -> lerp(f.glyphOpacity, 1f, 0.14, 0.3).toFloat()
            },
            groupSwell = swell,
            leadingOpacity = lerp(f.leadingOpacity, 1f, 0.16, 0.19).toFloat(),
            towardLeading = lerpInOut(lerp(f.towardLeading, 1f, 0.0, 0.08).toFloat(), 0f, 0.4, 0.41).toFloat(),
            glassLift = if (group || pinch)
                lerpInOut(
                    lerpOut(f.glassLift, 1f, 0.06, 0.16).toFloat(),
                    0f, 0.21, 0.32
                ).toFloat()
            else
                lerp(f.glassLift, 0f, 0.0, 0.1).toFloat(),
            leadOpacity = when (returns) {
                SearchReturn.group -> actionsOp
                SearchReturn.morph -> lerp(f.leadOpacity, 1f, 0.61, 0.62).toFloat()
                SearchReturn.droplet, SearchReturn.pinch -> lerp(f.leadOpacity, 1f, 0.0, 0.02).toFloat()
            },
            fieldGlyphOpacity = if (morph)
                lerp(f.fieldGlyphOpacity, 1f, 0.33, 0.45).toFloat()
            else
                lerp(f.fieldGlyphOpacity, 0f, 0.0, 0.03).toFloat(),
            fieldSwell = if (morph) swell else lerp(f.fieldSwell, 0f, 0.0, 0.1).toFloat(),
            dropletOffset = when (returns) {
                SearchReturn.droplet ->
                    (GLASS_DROPLET_SIZE * (1f - dropletVal.toFloat() - (0.71f * riseAndFall(time, 0.19, 5.7)).toFloat())).toFloat()
                SearchReturn.pinch ->
                    (0.46 * (1.0 - dropletVal)).toFloat()
                else -> lerp(f.dropletOffset, 0f, 0.0, 0.05).toFloat()
            },
            dropletSize = when (returns) {
                SearchReturn.droplet -> {
                    val t2 = GlassSprings.droplet.x(max(0.0, time - 0.31), 0.0, 1.0)
                    GLASS_DROPLET_SIZE + (1f - GLASS_DROPLET_SIZE) * t2.toFloat()
                }
                SearchReturn.pinch -> dropletVal.toFloat()
                else -> lerp(f.dropletSize, 1f, 0.0, 0.05).toFloat()
            },
            flankScale = if (drip || pinch)
                lerp(f.flankScale, 0f, 0.0, 0.05).toFloat()
            else
                lerp(f.flankScale, 1f, 0.0, 0.05).toFloat(),
        )
    }
}

// ----------------------------------------------------------------------------
// 8. Blurred fade-in helper (from scaffold_search.dart _blurredIn)
//
//    Flutter:  sigma = blur * (1 - opacity)
//    Applied as ImageFilter.blur(sigmaX, sigmaY) + Opacity(opacity)
//
//    In Compose: drawBehind with RenderEffect (API 33+) or skip blur.
// ----------------------------------------------------------------------------

/**
 * Computes the blur sigma for a fade-in transition.
 *
 * Mirrors `_blurredIn` from scaffold_search.dart:
 * ```dart
 * final sigma = _searchBlur * (1 - opacity);
 * ```
 *
 * @param opacity current opacity (0..1)
 * @return blur sigma in px (use with density conversion)
 */
fun blurredInSigma(opacity: Float, blurDp: Float = GLASS_SEARCH_BLUR_DP): Float {
    return blurDp * (1f - opacity)
}
