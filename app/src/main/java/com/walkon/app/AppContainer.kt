package com.walkon.app

import android.content.Context
import android.util.Log
import com.walkon.app.audio.CallerVoiceEngine
import com.walkon.app.data.BackupManager
import com.walkon.app.data.ScoliaRepository
import com.walkon.app.data.SettingsManager
import com.walkon.app.data.db.AppDatabase
import com.walkon.app.data.db.CareerRepository
import com.walkon.app.data.db.PlayerRepository
import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.UserProfileRepository
import com.walkon.app.domain.usecase.AdvanceSeasonUseCase
import com.walkon.app.domain.usecase.AdvanceTournamentRoundUseCase
import com.walkon.app.domain.usecase.CalculateGroupStandingsUseCase
import com.walkon.app.domain.usecase.CompleteMatchUseCase
import com.walkon.app.domain.usecase.GenerateBracketUseCase
import com.walkon.app.domain.usecase.GenerateSeasonCalendarUseCase
import com.walkon.app.domain.usecase.GetCareerPeriodStatsUseCase
import com.walkon.app.domain.usecase.GetHeadToHeadStatsUseCase
import com.walkon.app.domain.usecase.GetOrderOfMeritUseCase
import com.walkon.app.domain.usecase.GetPlayersUseCase
import com.walkon.app.domain.usecase.GetSeasonSummaryUseCase
import com.walkon.app.domain.usecase.GetTournamentSummaryUseCase
import com.walkon.app.domain.usecase.GetUserMatchHistoryUseCase
import com.walkon.app.domain.usecase.GetUserTournamentStatusUseCase
import com.walkon.app.domain.usecase.InitializeCareerOomUseCase
import com.walkon.app.domain.usecase.TournamentProgressionUseCase
import com.walkon.app.domain.usecase.TournamentQualificationUseCase
import com.walkon.app.webview.ScoliaWebViewManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Central dependency injection container for managing application-wide singletons
 * such as database, repositories, and use cases.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val _errorEvents = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 1)
    val errorEvents: SharedFlow<String> = _errorEvents.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun consumeErrorEvent() {
        _errorEvents.resetReplayCache()
    }

    fun reportError(actionLabel: String, throwable: Throwable) {
        if (throwable is CancellationException) {
            throw throwable
        }
        Log.e("AppError", "Fehler bei $actionLabel", throwable)
        val detail = throwable.cause?.message ?: throwable.message ?: throwable::class.java.simpleName
        val userMessage = if (settingsManager.debugMode) {
            "$actionLabel fehlgeschlagen: $detail"
        } else {
            "$actionLabel konnte nicht ausgeführt werden."
        }
        _errorEvents.tryEmit(userMessage)
    }

    /**
     * Singleton instance of the Room database.
     */
    val database: AppDatabase by lazy { AppDatabase.getDatabase(appContext) }

    /**
     * Singleton instance of Scolia repository.
     */
    val scoliaRepository: ScoliaRepository by lazy { ScoliaRepository(appContext) }

    /**
     * Singleton instance of Scolia web view manager.
     */
    val scoliaWebViewManager: ScoliaWebViewManager by lazy {
        ScoliaWebViewManager(appContext, scoliaRepository)
    }

    /**
     * Singleton instance of SharedPreferences settings manager.
     */
    val settingsManager: SettingsManager by lazy { SettingsManager(appContext) }

    /**
     * Singleton instance of caller voice engine.
     */
    val callerVoiceEngine: CallerVoiceEngine by lazy {
        CallerVoiceEngine(appContext, settingsManager)
    }

    /**
     * Singleton instance of player repository.
     */
    val playerRepository: PlayerRepository by lazy { PlayerRepository(database.playerDao()) }

    /**
     * Singleton instance of user profile repository.
     */
    val userProfileRepository: UserProfileRepository by lazy { UserProfileRepository(database.userProfileDao()) }

    /**
     * Singleton instance of tournament repository.
     */
    val tournamentRepository: TournamentRepository by lazy {
        TournamentRepository(
            database.tournamentDao(),
            database.tournamentMatchDao(),
            database.tournamentParticipantDao(),
            database,
            database.matchStatsDao()
        )
    }

    /**
     * Singleton instance of season repository.
     */
    val seasonRepository: SeasonRepository by lazy {
        SeasonRepository(
            database.seasonDao(),
            database.tourCardDao(),
            database.playerDao(),
            tournamentRepository
        )
    }

    /**
     * Use case for initializing career Order of Merit with historical placements.
     */
    val initializeCareerOomUseCase: InitializeCareerOomUseCase by lazy {
        InitializeCareerOomUseCase(
            seasonRepository = seasonRepository,
            tournamentRepository = tournamentRepository,
            playerRepository = playerRepository,
            readInitialPlacementsLines = {
                appContext.assets.open("initial_placements.csv")
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readLines() }
                    .asSequence()
            }
        )
    }

    /**
     * Singleton instance of career repository.
     */
    val careerRepository: CareerRepository by lazy {
        CareerRepository(
            database.careerDao(),
            seasonRepository,
            initializeCareerOomUseCase,
            database
        )
    }

    /**
     * Use case for generating season calendar.
     */
    val generateSeasonCalendarUseCase: GenerateSeasonCalendarUseCase by lazy {
        GenerateSeasonCalendarUseCase(tournamentRepository, seasonRepository)
    }

    /**
     * Use case for retrieving Order of Merit rankings.
     */
    val getOrderOfMeritUseCase: GetOrderOfMeritUseCase by lazy {
        GetOrderOfMeritUseCase(careerRepository, seasonRepository, tournamentRepository, playerRepository)
    }

    /**
     * Use case for fetching players.
     */
    val getPlayersUseCase: GetPlayersUseCase by lazy { GetPlayersUseCase(playerRepository) }

    /**
     * Use case for retrieving tournament summaries.
     */
    val getTournamentSummaryUseCase: GetTournamentSummaryUseCase by lazy { GetTournamentSummaryUseCase() }

    /**
     * Use case for retrieving user match history.
     */
    val getUserMatchHistoryUseCase: GetUserMatchHistoryUseCase by lazy {
        GetUserMatchHistoryUseCase(
            tournamentRepository = tournamentRepository,
            playerRepository = playerRepository,
            careerRepository = careerRepository
        )
    }

    /**
     * Use case for calculating career stats grouped by time period (day, month, year).
     */
    val getCareerPeriodStatsUseCase: GetCareerPeriodStatsUseCase by lazy {
        GetCareerPeriodStatsUseCase(
            tournamentRepository = tournamentRepository
        )
    }

    /**
     * Use case for calculating group standings.
     */
    val calculateGroupStandingsUseCase: CalculateGroupStandingsUseCase by lazy { CalculateGroupStandingsUseCase() }

    /**
     * Use case for getting user tournament status.
     */
    val getUserTournamentStatusUseCase: GetUserTournamentStatusUseCase by lazy {
        GetUserTournamentStatusUseCase(tournamentQualificationUseCase, calculateGroupStandingsUseCase)
    }

    /**
     * Use case for tournament qualification logic.
     */
    val tournamentQualificationUseCase: TournamentQualificationUseCase by lazy {
        TournamentQualificationUseCase(
            seasonRepository,
            playerRepository,
            tournamentRepository,
            careerRepository,
            getOrderOfMeritUseCase
        )
    }

    /**
     * Singleton instance of BackupManager.
     */
    val backupManager: BackupManager by lazy {
        BackupManager(appContext, database, settingsManager)
    }

    /**
     * Use case for generating tournament brackets.
     */
    val generateBracketUseCase: GenerateBracketUseCase by lazy {
        GenerateBracketUseCase(tournamentRepository, seasonRepository, tournamentQualificationUseCase)
    }

    /**
     * Use case for advancing tournament rounds.
     */
    val advanceTournamentRoundUseCase: AdvanceTournamentRoundUseCase by lazy {
        AdvanceTournamentRoundUseCase(
            tournamentRepository = tournamentRepository,
            seasonRepository = seasonRepository,
            autoBackupTrigger = backupManager
        )
    }

    /**
     * Use case for completing matches.
     */
    val completeMatchUseCase: CompleteMatchUseCase by lazy {
        CompleteMatchUseCase(
            tournamentRepository = tournamentRepository,
            playerRepository = playerRepository,
            advanceTournamentRoundUseCase = advanceTournamentRoundUseCase,
            seasonRepository = seasonRepository,
            careerRepository = careerRepository,
            settingsManager = settingsManager,
            autoBackupTrigger = backupManager
        )
    }

    /**
     * Use case for overall tournament progression.
     */
    val tournamentProgressionUseCase: TournamentProgressionUseCase by lazy {
        TournamentProgressionUseCase(
            completeMatchUseCase,
            advanceTournamentRoundUseCase,
            tournamentRepository,
            generateBracketUseCase,
            settingsManager
        )
    }

    /**
     * Use case for calculating season summaries.
     */
    val getSeasonSummaryUseCase: GetSeasonSummaryUseCase by lazy {
        GetSeasonSummaryUseCase(
            careerRepository = careerRepository,
            seasonRepository = seasonRepository,
            tournamentRepository = tournamentRepository,
            playerRepository = playerRepository,
            getOrderOfMeritUseCase = getOrderOfMeritUseCase
        )
    }

    /**
     * Use case for advancing to the next season.
     */
    val advanceSeasonUseCase: AdvanceSeasonUseCase by lazy {
        AdvanceSeasonUseCase(
            careerRepository = careerRepository,
            seasonRepository = seasonRepository,
            tournamentRepository = tournamentRepository,
            getOrderOfMeritUseCase = getOrderOfMeritUseCase
        )
    }

    /**
     * Use case for calculating Head to Head statistics between two players.
     */
    val getHeadToHeadStatsUseCase: GetHeadToHeadStatsUseCase by lazy {
        GetHeadToHeadStatsUseCase(
            seasonRepository = seasonRepository,
            tournamentRepository = tournamentRepository,
            getOrderOfMeritUseCase = getOrderOfMeritUseCase
        )
    }
}

/**
 * Extension property to easily retrieve the [AppContainer] from any [Context].
 */
val Context.appContainer: AppContainer
    get() = (applicationContext as WalkOnApp).appContainer
