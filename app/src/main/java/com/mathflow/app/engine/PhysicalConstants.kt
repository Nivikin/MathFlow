package com.mathflow.app.engine

enum class PhysicalConstantCategory(
    private val labelRu: String,
    private val labelEn: String
) {
    UNIVERSAL("Универс.", "Universal"),
    ELECTROMAGNETISM("Электр.", "Electromag."),
    ATOMIC("Атомная", "Atomic"),
    PHYSICO_CHEM("Физ.-хим.", "Phys.-Chem.");

    val label: String
        get() = EngineStrings.t(labelRu, labelEn)
}

/** Exact and CODATA 2022 physical constants for 100% offline scientific calculations. */
data class PhysicalConstantSpec(
    val symbol: String,
    private val nameRu: String,
    private val nameEn: String,
    val exactRational: Rational?,
    val approxValue: Double,
    private val unitRu: String,
    private val unitEn: String,
    val category: PhysicalConstantCategory = PhysicalConstantCategory.UNIVERSAL,
    val aliases: Set<String> = emptySet(),
    val caseSensitive: Boolean = false
) {
    val name: String
        get() = EngineStrings.t(nameRu, nameEn)

    val unit: String
        get() = EngineStrings.t(unitRu, unitEn)
}

object PhysicalConstants {
    val all: List<PhysicalConstantSpec> by lazy(LazyThreadSafetyMode.NONE) {
        listOf(
            // --- 1. Universal (10) ---
            PhysicalConstantSpec(
                symbol = "c",
                nameRu = "Скорость света в вакууме",
                nameEn = "Speed of light in vacuum",
                exactRational = Rational.of(299_792_458L),
                approxValue = 299_792_458.0,
                unitRu = "м/с",
                unitEn = "m/s",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("c0")
            ),
            PhysicalConstantSpec(
                symbol = "h",
                nameRu = "Постоянная Планка",
                nameEn = "Planck constant",
                exactRational = Rational.fromDecimalLiteral("6.62607015e-34"),
                approxValue = 6.62607015e-34,
                unitRu = "Дж·с",
                unitEn = "J·s",
                category = PhysicalConstantCategory.UNIVERSAL
            ),
            PhysicalConstantSpec(
                symbol = "ħ",
                nameRu = "Приведённая постоянная Планка",
                nameEn = "Reduced Planck constant",
                exactRational = null,
                approxValue = 1.0545718176461565e-34,
                unitRu = "Дж·с",
                unitEn = "J·s",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("hbar", "h_bar")
            ),
            PhysicalConstantSpec(
                symbol = "G",
                nameRu = "Гравитационная постоянная",
                nameEn = "Gravitational constant",
                exactRational = Rational.fromDecimalLiteral("6.67430e-11"),
                approxValue = 6.67430e-11,
                unitRu = "м³/(кг·с²)",
                unitEn = "m³/(kg·s²)",
                category = PhysicalConstantCategory.UNIVERSAL,
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "g",
                nameRu = "Стандартное ускорение свободного падения",
                nameEn = "Standard gravity",
                exactRational = Rational.fromDecimalLiteral("9.80665"),
                approxValue = 9.80665,
                unitRu = "м/с²",
                unitEn = "m/s²",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("g_n", "gn"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "Z_0",
                nameRu = "Волновое сопротивление вакуума",
                nameEn = "Characteristic impedance of vacuum",
                exactRational = null,
                approxValue = 376.730313668,
                unitRu = "Ом",
                unitEn = "Ω",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("Z0", "Z₀")
            ),
            PhysicalConstantSpec(
                symbol = "l_P",
                nameRu = "Планковская длина",
                nameEn = "Planck length",
                exactRational = null,
                approxValue = 1.616255e-35,
                unitRu = "м",
                unitEn = "m",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("lP")
            ),
            PhysicalConstantSpec(
                symbol = "m_P",
                nameRu = "Планковская масса",
                nameEn = "Planck mass",
                exactRational = null,
                approxValue = 2.176434e-8,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("mP"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "t_P",
                nameRu = "Планковское время",
                nameEn = "Planck time",
                exactRational = null,
                approxValue = 5.391247e-44,
                unitRu = "с",
                unitEn = "s",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("tP"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "T_P",
                nameRu = "Планковская температура",
                nameEn = "Planck temperature",
                exactRational = null,
                approxValue = 1.416784e32,
                unitRu = "К",
                unitEn = "K",
                category = PhysicalConstantCategory.UNIVERSAL,
                aliases = setOf("TP"),
                caseSensitive = true
            ),

            // --- 2. Electromagnetism (11) ---
            PhysicalConstantSpec(
                symbol = "q_e",
                nameRu = "Элементарный заряд",
                nameEn = "Elementary charge",
                exactRational = Rational.fromDecimalLiteral("1.602176634e-19"),
                approxValue = 1.602176634e-19,
                unitRu = "Кл",
                unitEn = "C",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("qe")
            ),
            PhysicalConstantSpec(
                symbol = "ε₀",
                nameRu = "Электрическая постоянная",
                nameEn = "Vacuum electric permittivity",
                exactRational = null,
                approxValue = 8.8541878188e-12,
                unitRu = "Ф/м",
                unitEn = "F/m",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("eps0", "ε0", "eps_0")
            ),
            PhysicalConstantSpec(
                symbol = "μ₀",
                nameRu = "Магнитная постоянная",
                nameEn = "Vacuum magnetic permeability",
                exactRational = null,
                approxValue = 1.25663706127e-6,
                unitRu = "Гн/м",
                unitEn = "H/m",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("mu0", "μ0", "mu_0")
            ),
            PhysicalConstantSpec(
                symbol = "k_e",
                nameRu = "Постоянная Кулона",
                nameEn = "Coulomb constant",
                exactRational = null,
                approxValue = 8.9875517862e9,
                unitRu = "Н·м²/Кл²",
                unitEn = "N·m²/C²",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("ke")
            ),
            PhysicalConstantSpec(
                symbol = "Φ₀",
                nameRu = "Квант магнитного потока",
                nameEn = "Magnetic flux quantum",
                exactRational = null,
                approxValue = 2.067833848e-15,
                unitRu = "Вб",
                unitEn = "Wb",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("Phi0", "phi0", "Φ0")
            ),
            PhysicalConstantSpec(
                symbol = "G_0",
                nameRu = "Квант проводимости",
                nameEn = "Conductance quantum",
                exactRational = null,
                approxValue = 7.748091729e-5,
                unitRu = "См",
                unitEn = "S",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("G0", "G₀")
            ),
            PhysicalConstantSpec(
                symbol = "K_J",
                nameRu = "Постоянная Джозефсона",
                nameEn = "Josephson constant",
                exactRational = null,
                approxValue = 4.835978484e14,
                unitRu = "Гц/В",
                unitEn = "Hz/V",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("KJ")
            ),
            PhysicalConstantSpec(
                symbol = "R_K",
                nameRu = "Постоянная фон Клитцинга",
                nameEn = "von Klitzing constant",
                exactRational = null,
                approxValue = 25812.80745,
                unitRu = "Ом",
                unitEn = "Ω",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("RK")
            ),
            PhysicalConstantSpec(
                symbol = "μ_B",
                nameRu = "Магнетон Бора",
                nameEn = "Bohr magneton",
                exactRational = null,
                approxValue = 9.2740100657e-24,
                unitRu = "Дж/Тл",
                unitEn = "J/T",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("muB", "mu_B")
            ),
            PhysicalConstantSpec(
                symbol = "μ_N",
                nameRu = "Ядерный магнетон",
                nameEn = "Nuclear magneton",
                exactRational = null,
                approxValue = 5.0507837393e-27,
                unitRu = "Дж/Тл",
                unitEn = "J/T",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("muN", "mu_N")
            ),
            PhysicalConstantSpec(
                symbol = "eV",
                nameRu = "Электронвольт",
                nameEn = "Electron volt",
                exactRational = Rational.fromDecimalLiteral("1.602176634e-19"),
                approxValue = 1.602176634e-19,
                unitRu = "Дж",
                unitEn = "J",
                category = PhysicalConstantCategory.ELECTROMAGNETISM,
                aliases = setOf("ev_J")
            ),

            // --- 3. Atomic & Nuclear (13) ---
            PhysicalConstantSpec(
                symbol = "m_e",
                nameRu = "Масса электрона",
                nameEn = "Electron mass",
                exactRational = null,
                approxValue = 9.1093837139e-31,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("me")
            ),
            PhysicalConstantSpec(
                symbol = "m_p",
                nameRu = "Масса протона",
                nameEn = "Proton mass",
                exactRational = null,
                approxValue = 1.67262192595e-27,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("mp"),
                caseSensitive = true
            ),
            PhysicalConstantSpec(
                symbol = "m_n",
                nameRu = "Масса нейтрона",
                nameEn = "Neutron mass",
                exactRational = null,
                approxValue = 1.67492750056e-27,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("mn")
            ),
            PhysicalConstantSpec(
                symbol = "m_μ",
                nameRu = "Масса мюона",
                nameEn = "Muon mass",
                exactRational = null,
                approxValue = 1.883531627e-28,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("m_mu", "mmu")
            ),
            PhysicalConstantSpec(
                symbol = "m_d",
                nameRu = "Масса дейтрона",
                nameEn = "Deuteron mass",
                exactRational = null,
                approxValue = 3.3435837768e-27,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("md")
            ),
            PhysicalConstantSpec(
                symbol = "m_α",
                nameRu = "Масса альфа-частицы",
                nameEn = "Alpha particle mass",
                exactRational = null,
                approxValue = 6.6446573450e-27,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("m_alpha", "malpha")
            ),
            PhysicalConstantSpec(
                symbol = "m_u",
                nameRu = "Атомная единица массы (Да)",
                nameEn = "Atomic mass constant (Da)",
                exactRational = null,
                approxValue = 1.66053906892e-27,
                unitRu = "кг",
                unitEn = "kg",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("amu", "Da")
            ),
            PhysicalConstantSpec(
                symbol = "α_fs",
                nameRu = "Постоянная тонкой структуры",
                nameEn = "Fine-structure constant",
                exactRational = null,
                approxValue = 7.2973525643e-3,
                unitRu = "1",
                unitEn = "1",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("alpha_fs", "alpha0")
            ),
            PhysicalConstantSpec(
                symbol = "a_0",
                nameRu = "Боровский радиус",
                nameEn = "Bohr radius",
                exactRational = null,
                approxValue = 5.29177210544e-11,
                unitRu = "м",
                unitEn = "m",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("a0", "a₀")
            ),
            PhysicalConstantSpec(
                symbol = "R_inf",
                nameRu = "Постоянная Ридберга",
                nameEn = "Rydberg constant",
                exactRational = null,
                approxValue = 10973731.568157,
                unitRu = "м⁻¹",
                unitEn = "m⁻¹",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("Rinf", "R_ryd")
            ),
            PhysicalConstantSpec(
                symbol = "λ_C",
                nameRu = "Комптоновская длина волны электрона",
                nameEn = "Compton wavelength",
                exactRational = null,
                approxValue = 2.42631023538e-12,
                unitRu = "м",
                unitEn = "m",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("lamC", "lambda_C")
            ),
            PhysicalConstantSpec(
                symbol = "r_e",
                nameRu = "Классический радиус электрона",
                nameEn = "Classical electron radius",
                exactRational = null,
                approxValue = 2.8179403205e-15,
                unitRu = "м",
                unitEn = "m",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("re_rad")
            ),
            PhysicalConstantSpec(
                symbol = "E_h",
                nameRu = "Энергия Хартри",
                nameEn = "Hartree energy",
                exactRational = null,
                approxValue = 4.3597447222060e-18,
                unitRu = "Дж",
                unitEn = "J",
                category = PhysicalConstantCategory.ATOMIC,
                aliases = setOf("Eh")
            ),

            // --- 4. Physico-Chemical & Thermodynamic (11) ---
            PhysicalConstantSpec(
                symbol = "k_B",
                nameRu = "Постоянная Больцмана",
                nameEn = "Boltzmann constant",
                exactRational = Rational.fromDecimalLiteral("1.380649e-23"),
                approxValue = 1.380649e-23,
                unitRu = "Дж/К",
                unitEn = "J/K",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("k_b", "kB")
            ),
            PhysicalConstantSpec(
                symbol = "N_A",
                nameRu = "Число Авогадро",
                nameEn = "Avogadro constant",
                exactRational = Rational.fromDecimalLiteral("6.02214076e23"),
                approxValue = 6.02214076e23,
                unitRu = "моль⁻¹",
                unitEn = "mol⁻¹",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("n_a", "NA")
            ),
            PhysicalConstantSpec(
                symbol = "R_gas",
                nameRu = "Универсальная газовая постоянная",
                nameEn = "Molar gas constant",
                exactRational = null,
                approxValue = 8.31446261815324,
                unitRu = "Дж/(моль·К)",
                unitEn = "J/(mol·K)",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("Rgas", "R_m")
            ),
            PhysicalConstantSpec(
                symbol = "F_C",
                nameRu = "Постоянная Фарадея",
                nameEn = "Faraday constant",
                exactRational = null,
                approxValue = 96485.33212331001,
                unitRu = "Кл/моль",
                unitEn = "C/mol",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("Faraday", "F_far")
            ),
            PhysicalConstantSpec(
                symbol = "σ_SB",
                nameRu = "Постоянная Стефана — Больцмана",
                nameEn = "Stefan–Boltzmann constant",
                exactRational = null,
                approxValue = 5.670374419e-8,
                unitRu = "Вт/(м²·К⁴)",
                unitEn = "W/(m²·K⁴)",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("sigma_SB", "sigmaSB")
            ),
            PhysicalConstantSpec(
                symbol = "b_W",
                nameRu = "Постоянная закона смещения Вина",
                nameEn = "Wien displacement constant",
                exactRational = null,
                approxValue = 2.897771955e-3,
                unitRu = "м·К",
                unitEn = "m·K",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("bW", "b_wien")
            ),
            PhysicalConstantSpec(
                symbol = "c_1",
                nameRu = "Первая радиационная постоянная",
                nameEn = "First radiation constant",
                exactRational = null,
                approxValue = 3.741771852e-16,
                unitRu = "Вт·м²",
                unitEn = "W·m²",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("c1", "c₁")
            ),
            PhysicalConstantSpec(
                symbol = "c_2",
                nameRu = "Вторая радиационная постоянная",
                nameEn = "Second radiation constant",
                exactRational = null,
                approxValue = 1.438776877e-2,
                unitRu = "м·К",
                unitEn = "m·K",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("c2", "c₂")
            ),
            PhysicalConstantSpec(
                symbol = "V_m",
                nameRu = "Молярный объём идеального газа (н.у.)",
                nameEn = "Molar volume of ideal gas (STP)",
                exactRational = null,
                approxValue = 22.41396954e-3,
                unitRu = "м³/моль",
                unitEn = "m³/mol",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("Vm")
            ),
            PhysicalConstantSpec(
                symbol = "p_atm",
                nameRu = "Стандартное атмосферное давление",
                nameEn = "Standard atmosphere",
                exactRational = Rational.of(101_325L),
                approxValue = 101_325.0,
                unitRu = "Па",
                unitEn = "Pa",
                category = PhysicalConstantCategory.PHYSICO_CHEM,
                aliases = setOf("atm", "p0")
            ),
            PhysicalConstantSpec(
                symbol = "T_0",
                nameRu = "Температура нуля по Цельсию",
                nameEn = "Zero degrees Celsius",
                exactRational = Rational.fromDecimalLiteral("273.15"),
                approxValue = 273.15,
                unitRu = "К",
                unitEn = "K",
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
