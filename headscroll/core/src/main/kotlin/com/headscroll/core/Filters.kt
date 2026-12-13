package com.headscroll.core

/** Filtre de lissage d'un signal scalaire. */
interface SignalFilter {
    fun filter(value: Float): Float
    fun reset()
}

/** Moyenne glissante sur les [window] dernières valeurs. */
class MovingAverageFilter(private val window: Int) : SignalFilter {
    init {
        require(window >= 1)
    }

    private val values = ArrayDeque<Float>(window)
    private var sum = 0f

    override fun filter(value: Float): Float {
        values.addLast(value)
        sum += value
        if (values.size > window) sum -= values.removeFirst()
        return sum / values.size
    }

    override fun reset() {
        values.clear()
        sum = 0f
    }
}

/**
 * Filtre de Kalman 1D (modèle « position constante »).
 * Moins de retard qu'une moyenne glissante à lissage équivalent.
 *
 * @param processNoise variance du mouvement réel entre deux images (plus grand = plus réactif).
 * @param measurementNoise variance du bruit de mesure (plus grand = plus lisse).
 */
class KalmanFilter1D(
    private val processNoise: Float = 0.8f,
    private val measurementNoise: Float = 4f,
) : SignalFilter {
    private var estimate = 0f
    private var errorCovariance = 1f
    private var initialized = false

    override fun filter(value: Float): Float {
        if (!initialized) {
            estimate = value
            errorCovariance = measurementNoise
            initialized = true
            return value
        }
        errorCovariance += processNoise
        val gain = errorCovariance / (errorCovariance + measurementNoise)
        estimate += gain * (value - estimate)
        errorCovariance *= (1f - gain)
        return estimate
    }

    override fun reset() {
        initialized = false
    }
}

/** Lisse les deux axes d'un [PoseSample]. Se remet à zéro quand le visage est perdu. */
class PoseSmoother(private val factory: () -> SignalFilter) {
    private val vertical = factory()
    private val horizontal = factory()

    fun smooth(sample: PoseSample): PoseSample {
        if (sample.faceCount == 0 || !sample.confident) {
            reset()
            return sample
        }
        return sample.copy(
            vertical = vertical.filter(sample.vertical),
            horizontal = horizontal.filter(sample.horizontal),
        )
    }

    fun reset() {
        vertical.reset()
        horizontal.reset()
    }

    companion object {
        /** Réglage pour les angles de tête (degrés). */
        fun forHead() = PoseSmoother { KalmanFilter1D(processNoise = 3f, measurementNoise = 3f) }

        /** Réglage pour les ratios de regard (bruit plus élevé relativement à l'amplitude). */
        fun forGaze() = PoseSmoother { KalmanFilter1D(processNoise = 0.0004f, measurementNoise = 0.0006f) }

        fun forMode(mode: TrackingMode) = if (mode == TrackingMode.HEAD) forHead() else forGaze()
    }
}
