package com.hexdominion.game.core.campaign

import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.model.*

enum class World(val id: Int, val title: String, val levels: IntRange) {
    FIRST(1, "İlk Fetih", 1..20),
    CASTLES(2, "Kaleler Çağı", 21..50),
    EMPIRES(3, "İmparatorluk Savaşları", 51..90),
    SIEGE(4, "Karanlık Kuşatma", 91..140),
    DOMINION(5, "Dünya Hakimiyeti", 141..200)
}

enum class LayoutPattern(val title: String) {
    PASS("Dar geçit"), CITADEL("Merkezi kale"), BARRIER("Dağ bariyeri"),
    ENERGY("Enerji merkezi"), RING("Çevrelenmiş başkent"), SPLIT("Bölünmüş imparatorluk"),
    FRONTS("Çoklu cephe"), POCKET("Kuşatma fırsatı"), WALL("Savunma hattı"), ASYMMETRY("Asimetrik başlangıç")
}

enum class TerrainPalette(val mountain: Int, val forest: Int, val energy: Int, val castle: Int) {
    MEADOW(4, 16, 10, 3), HIGHLANDS(12, 13, 4, 8),
    WILDS(7, 22, 8, 5), BADLANDS(11, 9, 5, 8), HEARTLAND(6, 12, 9, 9);

    fun sample(roll: Int): Terrain = when {
        roll < mountain -> Terrain.MOUNTAIN
        roll < mountain + forest -> Terrain.FOREST
        roll < mountain + forest + energy -> Terrain.ENERGY
        roll < mountain + forest + energy + castle -> Terrain.CASTLE
        else -> Terrain.PLAIN
    }
}

enum class GoalType {
    CAPITAL, LAND, ENERGY, SIEGE, HOLD, CUT, ELIMINATE, FORTS, UPGRADE, TIME, RESERVE
}

data class Goal(val type: GoalType, val amount: Int = 1) {
    init { require(amount > 0) }

    val description: String get() = when (type) {
        GoalType.CAPITAL -> "Kırmızı başkenti fethet"
        GoalType.LAND -> "$amount bölgeyi kontrol et"
        GoalType.ENERGY -> "$amount enerji bölgesini kontrol et"
        GoalType.SIEGE -> "Kuşatmayla $amount bölge al"
        GoalType.HOLD -> "Başkentini $amount tam tur koru"
        GoalType.CUT -> "$amount rakip bölgesinin ikmalini kes"
        GoalType.ELIMINATE -> "Bütün rakipleri ele"
        GoalType.FORTS -> "İşaretli kalelerden $amount tanesini kontrol et"
        GoalType.UPGRADE -> "$amount bölgeyi güçlendir"
        GoalType.TIME -> "$amount tur içinde tamamla"
        GoalType.RESERVE -> "En az $amount enerjiyle bitir"
    }
}

data class StartingRegion(val hex: HexCoordinate, val terrain: Terrain, val owner: Owner, val level: Int = 1)
data class StarCriteria(val second: List<Goal>, val third: Goal)

data class LevelDefinition(
    val id: Int,
    val world: World,
    val name: String,
    val seed: Long,
    val size: MapSize,
    val layout: LayoutPattern,
    val variant: Int,
    val terrain: TerrainPalette,
    val startingEnergy: Int,
    val enemyEnergy: Int,
    val opponents: Int,
    val difficulty: Difficulty,
    val powers: Set<Power>,
    val upgrades: Boolean,
    val maxTurns: Int,
    val mainGoals: List<Goal>,
    val stars: StarCriteria,
    val tutorial: String?,
    val startingRegions: List<StartingRegion> = emptyList()
) {
    val special: Boolean get() = id % 10 == 0
    val options: MatchOptions get() = MatchOptions(seed, opponents, size, difficulty)

    init {
        require(id in world.levels && name.isNotBlank() && variant >= 0)
        require(startingEnergy in 1..10 && enemyEnergy in 1..10 && opponents in 1..3)
        require(mainGoals.isNotEmpty() && stars.second.isNotEmpty() && maxTurns in 1..50)
        require((mainGoals + stars.second + stars.third).filter { it.type == GoalType.TIME || it.type == GoalType.HOLD }
            .all { it.amount <= maxTurns })
    }
}

data class CampaignRun(
    val definition: LevelDefinition,
    val forts: Set<HexCoordinate>,
    val marked: Set<HexCoordinate>,
    val isolatedAtStart: Int = 0,
    val peakCut: Int = 0,
    val upgradesMade: Int = 0,
    val survivedRounds: Int = 0
) {
    fun progress(game: GameState, goal: Goal): Int = when (goal.type) {
        GoalType.CAPITAL -> if (game.capitals[Owner.ENEMY_RED]?.let { game.cells[it]?.owner == Owner.PLAYER } == true) 1 else 0
        GoalType.LAND -> game.territory(Owner.PLAYER)
        GoalType.ENERGY -> game.cells.values.count { it.owner == Owner.PLAYER && it.terrain == Terrain.ENERGY }
        GoalType.SIEGE -> game.stats.besieged
        GoalType.HOLD -> survivedRounds
        GoalType.CUT -> peakCut
        GoalType.ELIMINATE -> if (game.turnOrder.none { it != Owner.PLAYER && game.alive(it) }) 1 else 0
        GoalType.FORTS -> forts.count { game.cells[it]?.owner == Owner.PLAYER }
        GoalType.UPGRADE -> upgradesMade
        GoalType.TIME -> if (game.turn <= goal.amount) goal.amount else 0
        GoalType.RESERVE -> game.energyOf(Owner.PLAYER)
    }

    fun met(game: GameState, goal: Goal): Boolean = progress(game, goal) >= goal.amount

    fun starsEarned(game: GameState): Int = when {
        game.outcome != Outcome.WIN -> 0
        !definition.stars.second.all { met(game, it) } -> 1
        !met(game, definition.stars.third) -> 2
        else -> 3
    }

    companion object {
        fun isolatedRivals(game: GameState): Int = game.turnOrder.asSequence()
            .filter { it != Owner.PLAYER && game.alive(it) }.sumOf {
                game.territory(it) - game.supplied(it).size
            }
    }
}

class CampaignCatalog private constructor(val levels: List<LevelDefinition>) {
    val lastId: Int get() = levels.size
    operator fun get(id: Int): LevelDefinition? = levels.getOrNull(id - 1)

    companion object {
        val builtIn: CampaignCatalog by lazy { read(campaignRows) }

        fun read(rows: List<String>): CampaignCatalog {
            val levels = rows.asSequence().filter { it.isNotBlank() && !it.startsWith('#') }
                .mapIndexed { index, row ->
                    try { parse(row.split('\t')) }
                    catch (error: IllegalArgumentException) {
                        throw IllegalArgumentException("Invalid campaign record ${index + 1}", error)
                    }
                }.toList()
            require(levels.map { it.id } == (1..200).toList()) { "Campaign IDs must be 1–200 in order" }
            return CampaignCatalog(levels)
        }

        private fun parse(fields: List<String>): LevelDefinition {
            require(fields.size in 17..18) { "Expected 17–18 tab-separated fields" }
            val id = fields[0].toInt()
            return LevelDefinition(
                id, World.entries.single { id in it.levels }, fields[1], fields[2].toLong(),
                MapSize.valueOf(fields[3]), LayoutPattern.valueOf(fields[4]), fields[5].toInt(),
                TerrainPalette.valueOf(fields[6]), fields[7].toInt(), fields[8].toInt(),
                fields[9].toInt(), Difficulty.valueOf(fields[10]),
                fields[11].split(',').filter { it.isNotBlank() }.mapTo(mutableSetOf(), Power::valueOf),
                fields[12].toBooleanStrict(), fields[13].toInt(),
                goals(fields[14]), StarCriteria(goals(fields[15]), goals(fields[16].substringBefore('|')).single()),
                fields[16].substringAfter('|', "").ifBlank { null },
                fields.getOrNull(17).orEmpty().split(';').filter { it.isNotBlank() }.map { tile ->
                    val values = tile.split(',')
                    require(values.size == 5)
                    StartingRegion(HexCoordinate(values[0].toInt(), values[1].toInt()),
                        Terrain.valueOf(values[2]), Owner.valueOf(values[3]), values[4].toInt())
                }
            )
        }

        private fun goals(field: String): List<Goal> = field.split('+').map {
            Goal(GoalType.valueOf(it.substringBefore(':')), it.substringAfter(':', "1").toInt())
        }
    }
}
