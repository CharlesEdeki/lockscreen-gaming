package dev.lsg.lockarcade

import android.app.Application
import dev.lsg.engine.GameCatalog
import dev.lsg.games.bricks.BricksGame
import dev.lsg.games.circuit.CircuitGame
import dev.lsg.games.dash.DashGame
import dev.lsg.games.dodge.DodgeGame
import dev.lsg.games.hop.HopGame
import dev.lsg.games.putt.PuttGame
import dev.lsg.games.snake.SnakeGame
import dev.lsg.games.stack.StackGame
import dev.lsg.games.starfighter.StarfighterGame
import dev.lsg.games.tally.TallyGame
import dev.lsg.lockscreen.LockScreenGames

class ArcadeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The one place that knows which games ship. Add a game module => add one line here.
        // Games marked classic stay in the build but are left out of the random rotation.
        LockScreenGames.catalog = GameCatalog(
            listOf(
                StackGame.info, HopGame.info, DashGame.info, StarfighterGame.info,
                CircuitGame.info, TallyGame.info, PuttGame.info,
                SnakeGame.info, BricksGame.info, DodgeGame.info,
            )
        )
    }
}
