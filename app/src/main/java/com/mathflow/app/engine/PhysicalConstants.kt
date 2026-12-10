package com.mathflow.app.engine

enum class PhysicalConstantCategory(val label: String) {
    UNIVERSAL("Универс."),
    ELECTROMAGNETISM("Электр."),
    ATOMIC("Атомная"),
    PHYSICO_CHEM("Физ.-хим.")
}

/** Exact and CODATA 2022 physical constants for 100% offline scientific calculations. */
data class PhysicalConstantSpec(
    val symbol: String,
    val name: String,
    val exactRational: Rational?,
    val approxValue: Double,
    val unit: String,
    val category: PhysicalConstantCategory = PhysicalConstantCategory.UNIVERSAL,
    val aliases: Set<String> = emptySet(),
    val caseSensitive: Boolean = false
)

object PhysicalConstants {
    val all: List<PhysicalConstantSpec> by lazy(LazyThreadSafetyMode.NONE) {
        listOf(
            // --- 1. Universal (10) ---
            PhysicalConstantSpec(
                symbol = "c",
                name = "Скорость света в вакууме",
                exactRational = Rational.of(299_792_458L),
                approxValue = 299_792_458.0,
                unit = "м/с",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("c0")
            ),
            PhysicalConstantSpec(
                symbol = "h",
                name = "Постоянная Планка",
                exactRational = Rational.fromDecimalLiteral("6.62607015e-34"),
                approxValue = 6.62607015e-34,
                unit = "Дж·с",
                category = PhysicalConstantCategory.UNIVERSAL
            ),
            PhysicalConstantSpec(
                symbol = "ħ",
                name = "Приведённая постоянная Планка",
                exactRational = null,
                approxValue = 1.0545718176461565e-34,
                unit = "Дж·с",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("hbar", "h_bar")
            ),
            PhysicalConstantSpec(
                symbol = "G",
                name = "Гравитационная постоянная",
                exactRational = Rational.fromDecimalLiteral("6.67430e-11"),
                approxValue = 6.67430e-11,
                unit = "м³/(кг·с²)",
                category = PhysicalConstantCategory.UNIVERSAL,
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "g",
                name = "Стандартное ускорение свободного падения",
                exactRational = Rational.fromDecimalLiteral("9.80665"),
                approxValue = 9.80665,
                unit = "м/с²",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("g_n", "gn"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "Z_0",
                name = "Волновое сопротивление вакуума",
                exactRational = null,
                approxValue = 376.730313668,
                unit = "Ом",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("Z0", "Z₀")
            ),
            PhysicalConstantSpec(
                symbol = "l_P",
                name = "Планковская длина",
                exactRational = null,
                approxValue = 1.616255e-35,
                unit = "м",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("lP")
            ),
            PhysicalConstantSpec(
                symbol = "m_P",
                name = "Планковская масса",
                exactRational = null,
                approxValue = 2.176434e-8,
                unit = "кг",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("mP"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "t_P",
                name = "Планковское время",
                exactRational = null,
                approxValue = 5.391247e-44,
                unit = "с",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("tP"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "T_P",
                name = "Планковская температура",
                exactRational = null,
                approxValue = 1.416784e32,
                unit = "К",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("TP"),
                caseSensitive = true
            ),

            // --- 2. Electromagnetism (11) ---
            PhysicalConstantSpec(
                symbol = "q_e",
                name = "Элементарный заряд",
                exactRational = Rational.fromDecimalLiteral("1.602176634e-19"),
                approxValue = 1.602176634e-19,
                unit = "Кл",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("qe")
            ),
            PhysicalConstantSpec(
                symbol = "ε₀",
                name = "Электрическая постоянная",
                exactRational = null,
                approxValue = 8.8541878188e-12,
                unit = "Ф/м",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("eps0", "ε0", "eps_0")
            ),
            PhysicalConstantSpec(
                symbol = "μ₀",
                name = "Магнитная постоянная",
                exactRational = null,
                approxValue = 1.25663706127e-6,
                unit = "Гн/м",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("mu0", "μ0", "mu_0")
            ),
            PhysicalConstantSpec(
                symbol = "k_e",
                name = "Постоянная Кулона",
                exactRational = null,
                approxValue = 8.9875517862e9,
                unit = "Н·м²/Кл²",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("ke")
            ),
            PhysicalConstantSpec(
                symbol = "Φ₀",
                name = "Квант магнитного потока",
                exactRational = null,
                approxValue = 2.067833848e-15,
                unit = "Вб",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("Phi0", "phi0", "Φ0")
            ),
            PhysicalConstantSpec(
                symbol = "G_0",
                name = "Квант проводимости",
                exactRational = null,
                approxValue = 7.748091729e-5,
                unit = "См",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("G0", "G₀")
            ),
            PhysicalConstantSpec(
                symbol = "K_J",
                name = "Постоянная Джозефсона",
                exactRational = null,
                approxValue = 4.835978484e14,
                unit = "Гц/В",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("KJ")
            ),
            PhysicalConstantSpec(
                symbol = "R_K",
                name = "Постоянная фон Клитцинга",
                exactRational = null,
                approxValue = 25812.80745,
                unit = "Ом",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("RK")
            ),
            PhysicalConstantSpec(
                symbol = "μ_B",
                name = "Магнетон Бора",
                exactRational = null,
                approxValue = 9.2740100657e-24,
                unit = "Дж/Тл",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("muB", "mu_B")
            ),
            PhysicalConstantSpec(
                symbol = "μ_N",
                name = "Ядерный магнетон",
                exactRational = null,
                approxValue = 5.0507837393e-27,
                unit = "Дж/Тл",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("muN", "mu_N")
            ),
            PhysicalConstantSpec(
                symbol = "eV",
                name = "Электронвольт",
                exactRational = Rational.fromDecimalLiteral("1.602176634e-19"),
                approxValue = 1.602176634e-19,
                unit = "Дж",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("ev_J")
            ),

            // --- 3. Atomic & Nuclear (13) ---
            PhysicalConstantSpec(
                symbol = "m_e",
                name = "Масса электрона",
                exactRational = null,
                approxValue = 9.1093837139e-31,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("me")
            ),
            PhysicalConstantSpec(
                symbol = "m_p",
                name = "Масса протона",
                exactRational = null,
                approxValue = 1.67262192595e-27,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("mp"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "m_n",
                name = "Масса нейтрона",
                exactRational = null,
                approxValue = 1.67492750056e-27,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("mn")
            ),
            PhysicalConstantSpec(
                symbol = "m_μ",
                name = "Масса мюона",
                exactRational = null,
                approxValue = 1.883531627e-28,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("m_mu", "mmu")
            ),
            PhysicalConstantSpec(
                symbol = "m_d",
                name = "Масса дейтрона",
                exactRational = null,
                approxValue = 3.3435837768e-27,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("md")
            ),
            PhysicalConstantSpec(
                symbol = "m_α",
                name = "Масса альфа-частицы",
                exactRational = null,
                approxValue = 6.6446573450e-27,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("m_alpha", "malpha")
            ),
            PhysicalConstantSpec(
                symbol = "m_u",
                name = "Атомная единица массы (Да)",
                exactRational = null,
                approxValue = 1.66053906892e-27,
                unit = "кг",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("amu", "Da")
            ),
            PhysicalConstantSpec(
                symbol = "α_fs",
                name = "Постоянная тонкой структуры",
                exactRational = null,
                approxValue = 7.2973525643e-3,
                unit = "1",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("alpha_fs", "alpha0")
            ),
            PhysicalConstantSpec(
                symbol = "a_0",
                name = "Боровский радиус",
                exactRational = null,
                approxValue = 5.29177210544e-11,
                unit = "м",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("a0", "a₀")
            ),
            PhysicalConstantSpec(
                symbol = "R_inf",
                name = "Постоянная Ридберга",
                exactRational = null,
                approxValue = 10973731.568157,
                unit = "м⁻¹",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("Rinf", "R_ryd")
            ),
            PhysicalConstantSpec(
                symbol = "λ_C",
                name = "Комптоновская длина волны электрона",
                exactRational = null,
                approxValue = 2.42631023538e-12,
                unit = "м",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("lamC", "lambda_C")
            ),
            PhysicalConstantSpec(
                symbol = "r_e",
                name = "Классический радиус электрона",
                exactRational = null,
                approxValue = 2.8179403205e-15,
                unit = "м",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("re_rad")
            ),
            PhysicalConstantSpec(
                symbol = "E_h",
                name = "Энергия Хартри",
                exactRational = null,
                approxValue = 4.3597447222060e-18,
                unit = "Дж",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("Eh")
            ),

            // --- 4. Physico-Chemical & Thermodynamic (11) ---
            PhysicalConstantSpec(
                symbol = "k_B",
                name = "Постоянная Больцмана",
                exactRational = Rational.fromDecimalLiteral("1.380649e-23"),
                approxValue = 1.380649e-23,
                unit = "Дж/К",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("k_b", "kB")
            ),
            PhysicalConstantSpec(
                symbol = "N_A",
                name = "Число Авогадро",
                exactRational = Rational.fromDecimalLiteral("6.02214076e23"),
                approxValue = 6.02214076e23,
                unit = "моль⁻¹",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("n_a", "NA")
            ),
            PhysicalConstantSpec(
                symbol = "R_gas",
                name = "Универсальная газовая постоянная",
                exactRational = null,
                approxValue = 8.31446261815324,
                unit = "Дж/(моль·К)",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("Rgas", "R_m")
            ),
            PhysicalConstantSpec(
                symbol = "F_C",
                name = "Постоянная Фарадея",
                exactRational = null,
                approxValue = 96485.33212331001,
                unit = "Кл/моль",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("Faraday", "F_far")
            ),
            PhysicalConstantSpec(
                symbol = "σ_SB",
                name = "Постоянная Стефана — Больцмана",
                exactRational = null,
                approxValue = 5.670374419e-8,
                unit = "Вт/(м²·К⁴)",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("sigma_SB", "sigmaSB")
            ),
            PhysicalConstantSpec(
                symbol = "b_W",
                name = "Постоянная закона смещения Вина",
                exactRational = null,
                approxValue = 2.897771955e-3,
                unit = "м·К",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("bW", "b_wien")
            ),
            PhysicalConstantSpec(
                symbol = "c_1",
                name = "Первая радиационная постоянная",
                exactRational = null,
                approxValue = 3.741771852e-16,
                unit = "Вт·м²",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("c1", "c₁")
            ),
            PhysicalConstantSpec(
                symbol = "c_2",
                name = "Вторая радиационная постоянная",
                exactRational = null,
                approxValue = 1.438776877e-2,
                unit = "м·К",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("c2", "c₂")
            ),
            PhysicalConstantSpec(
                symbol = "V_m",
                name = "Молярный объём идеального газа (н.у.)",
                exactRational = null,
                approxValue = 22.41396954e-3,
                unit = "м³/моль",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("Vm")
            ),
            PhysicalConstantSpec(
                symbol = "p_atm",
                name = "Стандартное атмосферное давление",
                exactRational = Rational.of(101_325L),
                approxValue = 101_325.0,
                unit = "Па",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("atm", "p0")
            ),
            PhysicalConstantSpec(
                symbol = "T_0",
                name = "Температура нуля по Цельсию",
                exactRational = Rational.fromDecimalLiteral("273.15"),
                approxValue = 273.15,
                unit = "К",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("T0", "T₀")
            )
        )
    }

    private val exactLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            all.forEach { spec ->
                if (spec.caseSensitive) {
                    put(spec.symbol, spec)
                    spec.aliases.forEach { put(it, spec) }
                }
            }
        }
    }

    private val ciLookup by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            all.forEach { spec ->
                if (!spec.caseSensitive) {
                    put(spec.symbol.lowercase(), spec)
                    spec.aliases.forEach { put(it.lowercase(), spec) }
                }
            }
        }
    }

    val alphanumericNames: List<String> by lazy(LazyThreadSafetyMode.NONE) {
        buildSet {
            all.forEach { spec ->
                if (spec.symbol.any { it in '0'..'9' }) add(spec.symbol)
                spec.aliases.filter { alias -> alias.any { it in '0'..'9' } }.forEach(::add)
            }
        }.sortedByDescending { it.length }
    }

    fun find(name: String): PhysicalConstantSpec? =
        exactLookup[name] ?: ciLookup[name.lowercase()]

    fun isPhysicalConstant(name: String): Boolean = find(name) != null

    fun preserveCaseIfNeeded(raw: String): String =
        exactLookup[raw]?.symbol ?: ciLookup[raw.lowercase()]?.symbol ?: raw.lowercase()
}
