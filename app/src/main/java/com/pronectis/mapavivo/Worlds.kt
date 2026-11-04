package com.pronectis.mapavivo

/** Los 27 mundos de Waypoint (MIT). `file` apunta a assets/styles/<file>.json. */
enum class World(val title: String, val file: String, val accent: Int, val ground: Int) {
    LOS_SANTOS("LOS SANTOS", "los_santos", 0xFFB6DB91.toInt(), 0xFF20221F.toInt()),
    OLD_WEST("OLD WEST", "old_west", 0xFFE4BE82.toInt(), 0xFFDAC8A2.toInt()),
    NIGHT_CITY("NIGHT CITY", "night_city", 0xFF6DE9DD.toInt(), 0xFF0C1019.toInt()),
    PIXEL("PIXEL WORLD", "pixel", 0xFFB8E088.toInt(), 0xFF566943.toInt()),
    GREEN_TERMINAL("GREEN TERMINAL", "green_terminal", 0xFF9AF477.toInt(), 0xFF071109.toInt()),
    SAN_ANDREAS("SAN ANDREAS", "san_andreas", 0xFFF2C877.toInt(), 0xFFC2C5AD.toInt()),
    HEAT("MIDNIGHT RUN", "heat", 0xFFFFA9E8.toInt(), 0xFF555946.toInt()),
    RIVIA("THE CONTINENT", "rivia", 0xFFD6D59A.toInt(), 0xFFB6AF8D.toInt()),
    VICE_COAST("VICE COAST", "vice_coast", 0xFFFFAFE1.toInt(), 0xFF94909D.toInt()),
    LIBERTY("LIBERTY CITY", "liberty", 0xFFFFD06D.toInt(), 0xFF222527.toInt()),
    CTOS("NUDLE MAPS", "ctos", 0xFF78C9FF.toInt(), 0xFFE5E9DD.toInt()),
    HYRULE("SHEIKAH SLATE", "hyrule", 0xFF81D9FF.toInt(), 0xFF4B4932.toInt()),
    SKYRIM("SKYRIM", "skyrim", 0xFFDCE9EE.toInt(), 0xFF859395.toInt()),
    LANDS_BETWEEN("LANDS BETWEEN", "lands_between", 0xFFE3CC8D.toInt(), 0xFFB1A789.toInt()),
    HORIZON("HORIZON", "horizon", 0xFFFF92D6.toInt(), 0xFF8A966A.toInt()),
    ASSASSIN("ANIMUS", "assassin", 0xFFEBD28C.toInt(), 0xFFB49B6E.toInt()),
    FAR_CRY("HOPE COUNTY", "far_cry", 0xFFF4D57B.toInt(), 0xFF6E7A60.toInt()),
    GHOST("TSUSHIMA", "ghost", 0xFFE8E5D7.toInt(), 0xFFC9CCC2.toInt()),
    BRIDGES("BRIDGES", "bridges", 0xFF9AE5DD.toInt(), 0xFF182B37.toInt()),
    HORIZON_WILDS("THE EMBRACE", "horizon_wilds", 0xFFF0DBAC.toInt(), 0xFF5B6251.toInt()),
    SPIDER("MANHATTAN", "spider", 0xFFFF9E9D.toInt(), 0xFF102A38.toInt()),
    HOGWARTS("HIGHLANDS", "hogwarts", 0xFFE5CE93.toInt(), 0xFF77765F.toInt()),
    STARFIELD("SURFACE MAP", "starfield", 0xFFEEF1E9.toInt(), 0xFF1B304B.toInt()),
    KINGDOM("BOHEMIA", "kingdom", 0xFFE6CF94.toInt(), 0xFFB2A37D.toInt()),
    SAINTS("STEELPORT", "saints", 0xFFD0A6FB.toInt(), 0xFF1B1C22.toInt()),
    JUST_CAUSE("MEDICI", "just_cause", 0xFF87ECDF.toInt(), 0xFF143748.toInt()),
    MAFIA("LOST HEAVEN", "mafia", 0xFFE8D29A.toInt(), 0xFFC1C1A4.toInt()),
    ;

    companion object {
        fun fromFile(file: String?): World = entries.firstOrNull { it.file == file } ?: LOS_SANTOS
    }
}
