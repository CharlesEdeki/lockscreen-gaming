package dev.lsg.engine

import kotlin.random.Random

/**
 * @param hint one line shown on the start screen.
 * @param classic kept playable but left out of the random rotation.
 */
class GameInfo(
    val id: String,
    val title: String,
    val hint: String = "",
    val classic: Boolean = false,
    val create: () -> Game,
)

/** The set of games available to the lock screen. Adding a game = adding one entry here. */
class GameCatalog(val games: List<GameInfo>) {
    init {
        require(games.isNotEmpty()) { "catalog needs at least one game" }
        require(games.map { it.id }.toSet().size == games.size) { "duplicate game ids" }
    }

    /** The games in the random rotation: all non-classic games, or every game if all are classic. */
    val rotation: List<GameInfo> = games.filter { !it.classic }.ifEmpty { games }

    /** Random pick from the rotation that avoids repeating [excludeId] when there is any alternative. */
    fun pickRandom(random: Random = Random.Default, excludeId: String? = null): GameInfo {
        val pool = if (rotation.size > 1) rotation.filter { it.id != excludeId } else rotation
        return pool[random.nextInt(pool.size)]
    }
}
