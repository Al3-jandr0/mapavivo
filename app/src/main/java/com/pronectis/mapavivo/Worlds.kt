package com.pronectis.mapavivo

/**
 * Mundos: cinco paletas propias inspiradas en la estética de GTA VI y los 27 de Waypoint (MIT).
 * `file` apunta a assets/styles/<file>.json. El resto son los colores originales del estilo:
 * los usan la miniatura y el editor ([Look]).
 */
enum class World(
    val title: String, val file: String, val accent: Int, val ground: Int,
    val water: Int, val road: Int, val major: Int, val park: Int,
    val avenue: Int, val building: Int, val text: Int,
) {
    LEONIDA_MISIONES("LEONIDA: MISIONES", "leonida_misiones", 0xFFF79BC2.toInt(), 0xFFC7CCD8.toInt(), 0xFF2B7C9F.toInt(), 0xFFE2E5EC.toInt(), 0xFFEEF0F5.toInt(), 0xFF7FAE7B.toInt(), 0xFFE2E5EC.toInt(), 0xFF94A7C9.toInt(), 0xFFFFFFFF.toInt()),
    LEONIDA_NOCHE("LEONIDA: NOCHE", "leonida_noche", 0xFFF79BC2.toInt(), 0xFF02061F.toInt(), 0xFF2A2A66.toInt(), 0xFF6A7085.toInt(), 0xFF9698A8.toInt(), 0xFF17564E.toInt(), 0xFF6A7085.toInt(), 0xFF2C3B68.toInt(), 0xFFFFFFFF.toInt()),
    VICE_SUNSET("VICE: ATARDECER", "vice_sunset", 0xFFFF7EB6.toInt(), 0xFF2B1442.toInt(), 0xFFF0647C.toInt(), 0xFF8A4A92.toInt(), 0xFFFFD483.toInt(), 0xFF4B2560.toInt(), 0xFFFF8F66.toInt(), 0xFF432261.toInt(), 0xFFFFE9D6.toInt()),
    VICE_NEON("VICE: NEÓN", "vice_neon", 0xFF35ECE2.toInt(), 0xFF0E0A20.toInt(), 0xFF0C2F52.toInt(), 0xFF7A2F8F.toInt(), 0xFF35ECE2.toInt(), 0xFF13303A.toInt(), 0xFFFF4FAE.toInt(), 0xFF241A47.toInt(), 0xFFF9E6FF.toInt()),
    LEONIDA("LEONIDA: PLAYA", "leonida", 0xFFFF4F9A.toInt(), 0xFFFBE2CF.toInt(), 0xFF35C3C9.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF7BAC.toInt(), 0xFF93CF9C.toInt(), 0xFFFFC987.toInt(), 0xFFF0C4B0.toInt(), 0xFF5A2A63.toInt()),
    LOS_SANTOS("LOS SANTOS", "los_santos", 0xFFB6DB91.toInt(), 0xFF20221F.toInt(), 0xFF182126.toInt(), 0xFF898989.toInt(), 0xFF898989.toInt(), 0xFF30362F.toInt(), 0xFF898989.toInt(), 0xFF383838.toInt(), 0xFFE1E1DA.toInt()),
    OLD_WEST("OLD WEST", "old_west", 0xFFE4BE82.toInt(), 0xFFDAC8A2.toInt(), 0xFFA9A58B.toInt(), 0xFFD9C69E.toInt(), 0xFFD9C69E.toInt(), 0xFFB9AE89.toInt(), 0xFFD9C69E.toInt(), 0xFFD0BD97.toInt(), 0xFF3B382D.toInt()),
    NIGHT_CITY("NIGHT CITY", "night_city", 0xFF6DE9DD.toInt(), 0xFF0C1019.toInt(), 0xFF070E19.toInt(), 0xFF286B78.toInt(), 0xFF286B78.toInt(), 0xFF152E32.toInt(), 0xFF286B78.toInt(), 0xFF8B2029.toInt(), 0xFF8FD6DD.toInt()),
    PIXEL("PIXEL WORLD", "pixel", 0xFFB8E088.toInt(), 0xFF566943.toInt(), 0xFF3D718B.toInt(), 0xFFC7C4A5.toInt(), 0xFFC7C4A5.toInt(), 0xFF3F6743.toInt(), 0xFFC7C4A5.toInt(), 0xFF777D6C.toInt(), 0xFFFAF4DA.toInt()),
    GREEN_TERMINAL("GREEN TERMINAL", "green_terminal", 0xFF9AF477.toInt(), 0xFF071109.toInt(), 0xFF030904.toInt(), 0xFF427D35.toInt(), 0xFF427D35.toInt(), 0xFF0F2211.toInt(), 0xFF427D35.toInt(), 0xFF102815.toInt(), 0xFF9AF477.toInt()),
    SAN_ANDREAS("SAN ANDREAS", "san_andreas", 0xFFF2C877.toInt(), 0xFFC2C5AD.toInt(), 0xFF789DBA.toInt(), 0xFFF4F0D8.toInt(), 0xFFF4F0D8.toInt(), 0xFF7E9C64.toInt(), 0xFFF4F0D8.toInt(), 0xFFA4A48E.toInt(), 0xFF252D27.toInt()),
    HEAT("MIDNIGHT RUN", "heat", 0xFFFFA9E8.toInt(), 0xFF555946.toInt(), 0xFF234B83.toInt(), 0xFFD2D2B6.toInt(), 0xFFD2D2B6.toInt(), 0xFF3A4932.toInt(), 0xFFD2D2B6.toInt(), 0xFF6A6A5A.toInt(), 0xFFE7CCEB.toInt()),
    RIVIA("THE CONTINENT", "rivia", 0xFFD6D59A.toInt(), 0xFFB6AF8D.toInt(), 0xFF607D7C.toInt(), 0xFFE4D6AE.toInt(), 0xFFE4D6AE.toInt(), 0xFF727F54.toInt(), 0xFFE4D6AE.toInt(), 0xFF93886B.toInt(), 0xFF33372C.toInt()),
    VICE_COAST("VICE COAST", "vice_coast", 0xFFFFAFE1.toInt(), 0xFF94909D.toInt(), 0xFF6B6D84.toInt(), 0xFFF6F1DD.toInt(), 0xFFF6F1DD.toInt(), 0xFF3D8960.toInt(), 0xFFF6F1DD.toInt(), 0xFFB4B4B0.toInt(), 0xFFFFF4EF.toInt()),
    LIBERTY("LIBERTY CITY", "liberty", 0xFFFFD06D.toInt(), 0xFF222527.toInt(), 0xFF121518.toInt(), 0xFF92999C.toInt(), 0xFF92999C.toInt(), 0xFF333C36.toInt(), 0xFF92999C.toInt(), 0xFF42484B.toInt(), 0xFFDBDFDA.toInt()),
    CTOS("NUDLE MAPS", "ctos", 0xFF78C9FF.toInt(), 0xFFE5E9DD.toInt(), 0xFF83CBE3.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFA9D4A8.toInt(), 0xFFFFFFFF.toInt(), 0xFFC8CED0.toInt(), 0xFF263B43.toInt()),
    HYRULE("SHEIKAH SLATE", "hyrule", 0xFF81D9FF.toInt(), 0xFF4B4932.toInt(), 0xFF112A3D.toInt(), 0xFFA69C64.toInt(), 0xFFA69C64.toInt(), 0xFF424A32.toInt(), 0xFFA69C64.toInt(), 0xFF5F5B3B.toInt(), 0xFFA4DAFA.toInt()),
    SKYRIM("SKYRIM", "skyrim", 0xFFDCE9EE.toInt(), 0xFF859395.toInt(), 0xFF526E7A.toInt(), 0xFFBDC4BE.toInt(), 0xFFBDC4BE.toInt(), 0xFF657E7B.toInt(), 0xFFBDC4BE.toInt(), 0xFF647577.toInt(), 0xFFF5F6EE.toInt()),
    LANDS_BETWEEN("LANDS BETWEEN", "lands_between", 0xFFE3CC8D.toInt(), 0xFFB1A789.toInt(), 0xFF798B89.toInt(), 0xFFE0D1AA.toInt(), 0xFFE0D1AA.toInt(), 0xFF798568.toInt(), 0xFFE0D1AA.toInt(), 0xFF817963.toInt(), 0xFFEEE2C5.toInt()),
    HORIZON("HORIZON", "horizon", 0xFFFF92D6.toInt(), 0xFF8A966A.toInt(), 0xFF5095A8.toInt(), 0xFFF5F0DD.toInt(), 0xFFF5F0DD.toInt(), 0xFF5C8058.toInt(), 0xFFF5F0DD.toInt(), 0xFFA3A18A.toInt(), 0xFFF6F1DF.toInt()),
    ASSASSIN("ANIMUS", "assassin", 0xFFEBD28C.toInt(), 0xFFB49B6E.toInt(), 0xFF426E82.toInt(), 0xFFE7D6AD.toInt(), 0xFFE7D6AD.toInt(), 0xFF8D9A63.toInt(), 0xFFE7D6AD.toInt(), 0xFFA49477.toInt(), 0xFFFFF1D5.toInt()),
    FAR_CRY("HOPE COUNTY", "far_cry", 0xFFF4D57B.toInt(), 0xFF6E7A60.toInt(), 0xFF496E79.toInt(), 0xFFDDD9BC.toInt(), 0xFFDDD9BC.toInt(), 0xFF46694A.toInt(), 0xFFDDD9BC.toInt(), 0xFF818777.toInt(), 0xFFF2EFDE.toInt()),
    GHOST("TSUSHIMA", "ghost", 0xFFE8E5D7.toInt(), 0xFFC9CCC2.toInt(), 0xFFA7B4B1.toInt(), 0xFFEEEADE.toInt(), 0xFFEEEADE.toInt(), 0xFF9BA69B.toInt(), 0xFFEEEADE.toInt(), 0xFFAEB4A8.toInt(), 0xFF242C27.toInt()),
    BRIDGES("BRIDGES", "bridges", 0xFF9AE5DD.toInt(), 0xFF182B37.toInt(), 0xFF101F32.toInt(), 0xFF86AAB1.toInt(), 0xFF86AAB1.toInt(), 0xFF253E3E.toInt(), 0xFF86AAB1.toInt(), 0xFF344953.toInt(), 0xFFB9E8E5.toInt()),
    HORIZON_WILDS("THE EMBRACE", "horizon_wilds", 0xFFF0DBAC.toInt(), 0xFF5B6251.toInt(), 0xFF516D71.toInt(), 0xFFC6B88C.toInt(), 0xFFC6B88C.toInt(), 0xFF354A33.toInt(), 0xFFC6B88C.toInt(), 0xFF707365.toInt(), 0xFFF3E8CD.toInt()),
    SPIDER("MANHATTAN", "spider", 0xFFFF9E9D.toInt(), 0xFF102A38.toInt(), 0xFF0B2031.toInt(), 0xFF4290A4.toInt(), 0xFF4290A4.toInt(), 0xFF164851.toInt(), 0xFF4290A4.toInt(), 0xFF1B6173.toInt(), 0xFFBCECF4.toInt()),
    HOGWARTS("HIGHLANDS", "hogwarts", 0xFFE5CE93.toInt(), 0xFF77765F.toInt(), 0xFF526D77.toInt(), 0xFFC4BEA0.toInt(), 0xFFC4BEA0.toInt(), 0xFF596C4B.toInt(), 0xFFC4BEA0.toInt(), 0xFF72765E.toInt(), 0xFFE9DFC5.toInt()),
    STARFIELD("SURFACE MAP", "starfield", 0xFFEEF1E9.toInt(), 0xFF1B304B.toInt(), 0xFF12273F.toInt(), 0xFF7196AF.toInt(), 0xFF7196AF.toInt(), 0xFF28485D.toInt(), 0xFF7196AF.toInt(), 0xFF36546A.toInt(), 0xFFDCE9ED.toInt()),
    KINGDOM("BOHEMIA", "kingdom", 0xFFE6CF94.toInt(), 0xFFB2A37D.toInt(), 0xFF8CAAA5.toInt(), 0xFFE7D4AA.toInt(), 0xFFE7D4AA.toInt(), 0xFF76805A.toInt(), 0xFFE7D4AA.toInt(), 0xFFA39472.toInt(), 0xFF3C392B.toInt()),
    SAINTS("STEELPORT", "saints", 0xFFD0A6FB.toInt(), 0xFF1B1C22.toInt(), 0xFF3E5962.toInt(), 0xFF7C8490.toInt(), 0xFF7C8490.toInt(), 0xFF2D3740.toInt(), 0xFF7C8490.toInt(), 0xFF363740.toInt(), 0xFFE0DDEB.toInt()),
    JUST_CAUSE("MEDICI", "just_cause", 0xFF87ECDF.toInt(), 0xFF143748.toInt(), 0xFF0B2539.toInt(), 0xFF6FA4AD.toInt(), 0xFF6FA4AD.toInt(), 0xFF235C5D.toInt(), 0xFF6FA4AD.toInt(), 0xFF305360.toInt(), 0xFFC4EDEF.toInt()),
    MAFIA("LOST HEAVEN", "mafia", 0xFFE8D29A.toInt(), 0xFFC1C1A4.toInt(), 0xFF83B1B1.toInt(), 0xFFE8D174.toInt(), 0xFFE8D174.toInt(), 0xFF8CA66B.toInt(), 0xFFE8D174.toInt(), 0xFFAAA99A.toInt(), 0xFF3E453C.toInt()),
    ;

    /** Las paletas inspiradas en GTA VI: van primero y son las que se están puliendo. */
    val isGta6 get() = this <= LEONIDA

    /** Color de fondo del ícono de un negocio: de noche todos tiran al celeste violáceo, para que no encandilen. */
    fun shopColor(color: Int): Int = if (this != LEONIDA_NOCHE) color else {
        fun mix(shift: Int) = ((color shr shift and 0xFF) * 0.35f + (0x8794E6 shr shift and 0xFF) * 0.65f).toInt() shl shift
        0xFF shl 24 or mix(16) or mix(8) or mix(0)
    }

    companion object {
        /** Estilos de Waypoint que ya traían edificios en 3D. */
        val BUILT_IN_3D get() = setOf(NIGHT_CITY, FAR_CRY, PIXEL, SPIDER)

        fun fromFile(file: String?): World = entries.firstOrNull { it.file == file } ?: LEONIDA_MISIONES
    }
}
