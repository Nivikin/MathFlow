package com.mathflow.app.engine

/** Exact and CODATA physical constants for offline numeric calculations. */
data class PhysicalConstantSpec(
    val symbol: String,
    val name: String,
    val exactRational: Rational?,
    val approxValue: Double,
    val unit: String,
    val aliases: Set<String> = emptySet(),
    val caseSensitive: Boolean = false
)

object PhysicalConstants {
    val all: List<PhysicalConstantSpec> by lazy(LazyThreadSafetyMode.NONE) {
        listOf(
            PhysicalConstantSpec(
                symbol = "c",
                name = "Скорость света",
                exactRational = Rational.of(299_792_458L),
                approxValue = 299_792_458.0,
                unit = "м/с"
            ),
            PhysicalConstantSpec(
                symbol = "g",
                name = "Ускорение свободного падения",
                exactRational = Rational.fromDecimalLiteral("9.80665"),
                approxValue = 9.80665,
                unit = "м/с²",
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "h",
                name = "Постоянная Планка",
                exactRational = Rational.fromDecimalLiteral("6.62607015e-34"),
                approxValue = 6.62607015e-34,
                unit = "Дж·с"
            ),
            PhysicalConstantSpec(
                symbol = "k_B",
                name = "Постоянная Больцмана",
                exactRational = Rational.fromDecimalLiteral("1.380649e-23"),
                approxValue = 1.380649e-23,
                unit = "Дж/К",
                aliases = setOf("k_b", "kB")
            ),
            PhysicalConstantSpec(
                symbol = "N_A",
                name = "Число Авогадро",
                exactRational = Rational.fromDecimalLiteral("6.02214076e23"),
                approxValue = 6.02214076e23,
                unit = "моль⁻¹",
                aliases = setOf("n_a", "NA")
            ),
            PhysicalConstantSpec(
                symbol = "q_e",
                name = "Заряд электрона",
                exactRational = Rational.fromDecimalLiteral("1.602176634e-19"),
                approxValue = 1.602176634e-19,
                unit = "Кл",
                aliases = setOf("qe")
            ),
            PhysicalConstantSpec(
                symbol = "ε₀",
                name = "Электрическая постоянная",
                exactRational = null,
                approxValue = 8.8541878128e-12,
                unit = "Ф/м",
                aliases = setOf("eps0", "ε0")
            ),
            PhysicalConstantSpec(
                symbol = "μ₀",
                name = "Магнитная постоянная",
                exactRational = null,
                approxValue = 1.25663706212e-6,
                unit = "Гн/м",
                aliases = setOf("mu0", "μ0")
            ),
            PhysicalConstantSpec(
                symbol = "G",
                name = "Гравитационная постоянная",
                exactRational = Rational.fromDecimalLiteral("6.67430e-11"),
                approxValue = 6.67430e-11,
                unit = "м³/(кг·с²)",
                caseSensitive = true
            )
        )
    }

    private val exactLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            all.forEach { spec ->
                if (spec.caseSensitive) {
                    put(spec.symbol, spec)
                }
            }
        }
    }

    private val ciLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            all.forEach { spec ->
                if (!spec.caseSensitive) {
                    put(spec.symbol.lowercase(), spec)
                }
                spec.aliases.forEach { put(it.lowercase(), spec) }
            }
        }
    }

    fun find(name: String): PhysicalConstantSpec? =
        exactLookup[name] ?: ciLookup[name.lowercase()]

    fun isPhysicalConstant(name: String): Boolean = find(name) != null

    fun preserveCaseIfNeeded(raw: String): String =
        exactLookup[raw]?.symbol ?: ciLookup[raw.lowercase()]?.symbol ?: raw.lowercase()
}
