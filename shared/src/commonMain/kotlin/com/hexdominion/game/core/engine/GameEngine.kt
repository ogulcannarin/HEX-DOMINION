package com.hexdominion.game.core.engine

import com.hexdominion.game.core.balance.GameBalanceConfig
import com.hexdominion.game.core.campaign.CampaignMap
import com.hexdominion.game.core.campaign.CampaignRun
import com.hexdominion.game.core.campaign.LevelDefinition
import com.hexdominion.game.core.conquest.ConquestManager
import com.hexdominion.game.core.hex.HexCoordinate
import com.hexdominion.game.core.hex.MapGenerator
import com.hexdominion.game.core.model.*

class GameEngine(val balance: GameBalanceConfig = GameBalanceConfig()) {
    fun newGame(seed: Long, radius: Int = balance.startingRadius): GameState =
        MapGenerator(balance).generate(seed, radius)

    fun newGame(options: MatchOptions): GameState =
        MapGenerator(balance).generate(options.seed, options.size.radius, options)

    fun newGame(level: LevelDefinition): GameState = CampaignMap(balance, level).build()

    fun turnLimit(state: GameState): Int = state.campaign?.definition?.maxTurns ?: balance.maxTurns

    fun inspect(state: GameState, coordinate: HexCoordinate, owner: Owner = state.actor): MoveCheck =
        withEnergy(state, owner, checkTerritory(state, coordinate, owner, state::supplied))

    fun candidates(state: GameState, owner: Owner = state.actor): Map<HexCoordinate, Int> {
        if (state.outcome != null || !state.alive(owner)) return emptyMap()
        return frontier(state, owner).mapNotNull { hex ->
            checkTerritory(state, hex, owner, state::supplied).cost?.let { hex to it }
        }.toMap()
    }

    fun defense(state: GameState, cell: HexCell): Int =
        defense(state, cell, cell.coordinate in state.supplied(cell.owner))

    fun regeneration(state: GameState, owner: Owner): Int {
        val production = state.supplied(owner).sumOf { state.cells.getValue(it).energyProduction }
        return if (state.options == null) balance.turnRegeneration + production else {
            balance.advancedTurnRegeneration + production.coerceAtMost(balance.advancedProductionCap)
        }
    }

    fun inspectUpgrade(state: GameState, coordinate: HexCoordinate): MoveCheck {
        val error = when {
            state.outcome != null -> MoveError.FINISHED
            state.options == null -> MoveError.CLASSIC_RULES
            state.campaign?.definition?.upgrades == false -> MoveError.LEVEL_RESTRICTION
            state.tactics.capturesLeft != null -> MoveError.BLITZ_ACTIVE
            else -> null
        }
        if (error != null) return MoveCheck(null, error)
        val cell = state.cells[coordinate] ?: return MoveCheck(null, MoveError.OUTSIDE)
        if (cell.owner != state.actor || cell.terrain == Terrain.MOUNTAIN) return MoveCheck(null, MoveError.INVALID_TARGET)
        val cost = balance.upgradeCosts.getOrNull(cell.level - 1) ?: return MoveCheck(null, MoveError.MAX_LEVEL)
        return withEnergy(state, state.actor, MoveCheck(cost))
    }

    fun powerAvailability(state: GameState, power: Power): MoveError? = when {
        state.outcome != null -> MoveError.FINISHED
        state.options == null -> MoveError.CLASSIC_RULES
        state.campaign?.let { power !in it.definition.powers } == true -> MoveError.LEVEL_RESTRICTION
        state.tactics.spentPower -> MoveError.POWER_USED
        state.tactics.cooldown(state.actor, power, state.turn) > 0 -> MoveError.COOLDOWN
        power == Power.OVERCHARGE && state.energyOf(state.actor) == balance.maxEnergy -> MoveError.FULL_ENERGY
        else -> null
    }

    fun inspectPower(state: GameState, action: GameAction.Activate): MoveError? {
        powerAvailability(state, action.power)?.let { return it }
        val cell = action.target?.let(state.cells::get)
        val valid = when (action.power) {
            Power.BLITZ, Power.OVERCHARGE -> action.target == null
            Power.SHIELD -> cell?.owner == state.actor
            Power.SABOTAGE -> cell != null && cell.owner != Owner.NEUTRAL &&
                state.alive(cell.owner) && inspect(state, cell.coordinate).cost != null
        }
        return if (valid) null else MoveError.INVALID_TARGET
    }

    fun play(state: GameState, owner: Owner, action: GameAction): MoveResult {
        if (state.outcome != null) return MoveResult(state, error = MoveError.FINISHED)
        if (owner != state.actor || !state.alive(owner)) return MoveResult(state, error = MoveError.WRONG_TURN)
        return when (action) {
            GameAction.Pass -> MoveResult(finishTurn(countMove(state)))
            is GameAction.Capture -> capture(state, action.coordinate)
            is GameAction.Upgrade -> upgrade(state, action.coordinate)
            is GameAction.Activate -> activate(state, action)
        }
    }

    private fun capture(state: GameState, coordinate: HexCoordinate): MoveResult {
        val check = inspect(state, coordinate)
        if (check.error != null) return MoveResult(state, error = check.error)
        val owner = state.actor
        val captures = ConquestManager.capture(state, coordinate)
        val cells = state.cells.toMutableMap()
        val changed = captures.mapTo(mutableSetOf()) { it.before.coordinate }
        for (event in captures) cells[event.before.coordinate] = event.before.copy(owner = owner, level = 1)
        val eliminated = state.capitals.entries.firstOrNull { (faction, capital) ->
            capital == coordinate && faction != owner && state.alive(faction)
        }?.key
        if (eliminated != null && state.options != null) {
            for ((hex, cell) in cells.entries.toList()) {
                if (cell.owner == eliminated) {
                    changed.add(hex)
                    cells[hex] = cell.copy(owner = Owner.NEUTRAL, level = 1)
                }
            }
        }

        val remaining = state.energyOf(owner) - checkNotNull(check.cost)
        val energyBonus = if (state.options == null) balance.energyCaptureBonus else balance.advancedEnergyCaptureBonus
        val bonus = (captures.count { it.before.terrain == Terrain.ENERGY } * energyBonus)
            .coerceAtMost(balance.maxEnergy - remaining)
        val stats = state.stats.copy(moves = state.stats.moves + 1).let {
            if (owner == Owner.PLAYER) it.copy(
                captured = it.captured + captures.size,
                besieged = it.besieged + captures.count { event -> event.wave > 0 }
            ) else it
        }
        val capturesLeft = state.tactics.capturesLeft?.minus(1)
        val trace = if (state.options != null && state.campaign == null && !state.survival && state.turnOrder.size == 2) {
            (state.duelCaptures + captures.filter { it.before.owner != Owner.NEUTRAL }.map {
                DuelCapture(it.before.coordinate, state.turn)
            }).takeLast(14)
        } else state.duelCaptures
        var updated = state.copy(cells = cells,
            energy = state.energy + (owner to remaining + bonus), stats = stats, duelCaptures = trace,
            tactics = state.tactics.copy(capturesLeft = capturesLeft, effects = state.tactics.effects.filter {
                it.target !in changed && it.caster != eliminated
            }))
        if (owner == Owner.PLAYER) state.campaign?.let { run ->
            val cut = (CampaignRun.isolatedRivals(updated) - run.isolatedAtStart).coerceAtLeast(0)
            if (cut > run.peakCut) updated = updated.copy(campaign = run.copy(peakCut = cut))
        }
        val next = victory(updated) ?: if (capturesLeft != null && capturesLeft > 0) updated else finishTurn(updated)
        return MoveResult(next, captures, bonus, eliminated = eliminated, spentEnergy = check.cost)
    }

    private fun upgrade(state: GameState, coordinate: HexCoordinate): MoveResult {
        val check = inspectUpgrade(state, coordinate)
        if (check.error != null) return MoveResult(state, error = check.error)
        val cell = state.cells.getValue(coordinate)
        val energy = state.energyOf(state.actor) - checkNotNull(check.cost)
        val mission = state.campaign?.let {
            if (state.actor == Owner.PLAYER) it.copy(upgradesMade = it.upgradesMade + 1) else it
        }
        val next = countMove(state.copy(cells = state.cells + (coordinate to cell.copy(level = cell.level + 1)),
            energy = state.energy + (state.actor to energy), campaign = mission))
        return MoveResult(finishTurn(next), upgrade = coordinate, spentEnergy = check.cost)
    }

    private fun activate(state: GameState, action: GameAction.Activate): MoveResult {
        val error = inspectPower(state, action)
        if (error != null) return MoveResult(state, error = error)
        val owner = state.actor
        val rule = balance.powers.getValue(action.power)
        val tactics = state.tactics.copy(spentPower = true,
            readyOnTurn = state.tactics.readyOnTurn + ((owner to action.power) to state.turn + rule.cooldown))
        val updated = when (action.power) {
            Power.BLITZ -> state.copy(tactics = tactics.copy(capturesLeft = rule.amount))
            Power.OVERCHARGE -> state.copy(tactics = tactics, energy = state.energy +
                (owner to (state.energyOf(owner) + rule.amount).coerceAtMost(balance.maxEnergy)))
            Power.SHIELD, Power.SABOTAGE -> state.copy(tactics = tactics.copy(effects = tactics.effects + TimedDefense(
                action.power, owner, checkNotNull(action.target), state.turn + rule.duration
            )))
        }
        return MoveResult(updated, bonusEnergy = updated.energyOf(owner) - state.energyOf(owner),
            power = PowerEvent(action.power, owner, action.target))
    }

    private fun withEnergy(state: GameState, owner: Owner, check: MoveCheck): MoveCheck =
        if (check.cost != null && check.cost > state.energyOf(owner)) check.copy(error = MoveError.LOW_ENERGY) else check

    private fun checkTerritory(
        state: GameState, coordinate: HexCoordinate, owner: Owner,
        supplied: (Owner) -> Set<HexCoordinate>
    ): MoveCheck {
        if (state.outcome != null) return MoveCheck(null, MoveError.FINISHED)
        val cell = state.cells[coordinate] ?: return MoveCheck(null, MoveError.OUTSIDE)
        val error = when {
            cell.owner == owner -> MoveError.OWNED
            cell.terrain == Terrain.MOUNTAIN -> MoveError.MOUNTAIN
            state.grid.neighborsOf(coordinate).none { state.cells.getValue(it).owner == owner } -> MoveError.NOT_ADJACENT
            else -> null
        }
        if (error != null) return MoveCheck(null, error)
        val defense = if (cell.owner == Owner.NEUTRAL) 0 else defense(state, cell, coordinate in supplied(cell.owner))
        return MoveCheck(cell.captureCost + defense)
    }

    private fun defense(state: GameState, cell: HexCell, supplied: Boolean): Int {
        if (cell.owner == Owner.NEUTRAL) return 0
        if (state.options == null) return cell.defense
        val modifiers = state.tactics.effects.filter { it.target == cell.coordinate }.sumOf {
            val amount = balance.powers.getValue(it.power).amount
            if (it.power == Power.SHIELD) amount else -amount
        }
        val penalty = if (supplied) 0 else balance.unsuppliedPenalty
        return (cell.defense + balance.upgradeDefense[cell.level - 1] + modifiers - penalty).coerceAtLeast(0)
    }

    private fun victory(state: GameState): GameState? {
        val active = state.turnOrder.filter(state::alive)
        if (state.survival) return if (Owner.PLAYER in active) null
            else state.copy(outcome = Outcome.LOSS, winner = active.singleOrNull())
        state.campaign?.let { mission ->
            return when {
                Owner.PLAYER !in active -> state.copy(outcome = Outcome.LOSS, winner = active.singleOrNull())
                mission.definition.mainGoals.all { mission.met(state, it) } -> end(state, Owner.PLAYER)
                else -> null
            }
        }
        if (state.options == null && Owner.PLAYER !in active) return state.copy(outcome = Outcome.LOSS, winner = active.singleOrNull())
        val winner = active.singleOrNull() ?: return null
        return end(state, winner)
    }

    private fun finishTurn(before: GameState): GameState {
        var state = before
        victory(state)?.let { return it }
        val active = state.turnOrder.filter(state::alive)
        val index = state.turnOrder.indexOf(state.actor)
        val next = state.turnOrder.drop(index + 1).firstOrNull { it in active }
        val mission = state.campaign
        if (next == null && mission != null) {
            state = state.copy(campaign = mission.copy(survivedRounds = mission.survivedRounds + 1))
            victory(state)?.let { return it }
            if (state.turn >= turnLimit(state)) return state.copy(outcome = Outcome.LOSS)
        }
        if (next == null && !state.survival && state.turn >= turnLimit(state)) {
            val territories = active.associateWith(state::territory)
            val high = territories.values.maxOrNull()
            return end(state, active.singleOrNull { territories[it] == high })
        }
        if (mission == null && !state.survival && active.none { canEverCapture(state, it) }) return end(state, null)

        val actor = next ?: active.first()
        val turn = state.turn + if (next == null) 1 else 0
        val energy = if (state.turn == 1 && next != null) state.energy else state.energy + (
            actor to (state.energyOf(actor) + regeneration(state, actor)).coerceAtMost(balance.maxEnergy)
        )
        return state.copy(actor = actor, turn = turn, energy = energy, tactics = state.tactics.copy(
            spentPower = false, capturesLeft = null, effects = state.tactics.effects.filterNot {
                it.caster == actor && it.expiresOnTurn <= turn
            }
        ))
    }

    private fun canEverCapture(state: GameState, owner: Owner): Boolean {
        val canRefill = regeneration(state, owner) > 0 || state.options != null
        val potential = if (canRefill) balance.maxEnergy else state.energyOf(owner)
        if (state.options == null) return candidates(state, owner).values.any { it <= potential }
        // Optimistic bounds include expiring shields and a future sabotage.
        val sabotage = balance.powers.getValue(Power.SABOTAGE).amount
        return frontier(state, owner).any { coordinate ->
            val cell = state.cells.getValue(coordinate)
            val minimumDefense = if (cell.owner == Owner.NEUTRAL) 0 else
                (cell.defense + balance.upgradeDefense[cell.level - 1] - balance.unsuppliedPenalty - sabotage)
                    .coerceAtLeast(0)
            cell.owner != owner && cell.terrain != Terrain.MOUNTAIN && cell.captureCost + minimumDefense <= potential
        }
    }

    private fun frontier(state: GameState, owner: Owner): Sequence<HexCoordinate> =
        state.cells.values.asSequence().filter { it.owner == owner }
            .flatMap { state.grid.neighborsOf(it.coordinate).asSequence() }.distinct()

    private fun countMove(state: GameState): GameState = state.copy(stats = state.stats.copy(moves = state.stats.moves + 1))

    private fun end(state: GameState, winner: Owner?): GameState = state.copy(winner = winner, outcome = when (winner) {
        null -> Outcome.DRAW
        Owner.PLAYER -> Outcome.WIN
        else -> Outcome.LOSS
    })
}
