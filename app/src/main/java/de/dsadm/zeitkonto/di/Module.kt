package de.dsadm.zeitkonto.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.dsadm.zeitkonto.data.db.ZeitkontoDatabase
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepositoryImpl
import de.dsadm.zeitkonto.data.repository.IdGenerator
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.KonfigurationRepositoryImpl
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.KontoRepositoryImpl
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepository
import de.dsadm.zeitkonto.data.repository.ZeitbuchungRepositoryImpl
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import android.os.Build
import de.dsadm.zeitkonto.BuildConfig
import de.dsadm.zeitkonto.data.backup.AppInfo
import de.dsadm.zeitkonto.data.backup.GeheimnisSpeicher
import de.dsadm.zeitkonto.data.backup.KeystoreGeheimnisSpeicher
import de.dsadm.zeitkonto.schnellzugriff.SchnellzugriffAktualisierer
import de.dsadm.zeitkonto.schnellzugriff.SystemAktualisierer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import javax.inject.Qualifier
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun datenbank(@ApplicationContext context: Context): ZeitkontoDatabase =
        Room.databaseBuilder(context, ZeitkontoDatabase::class.java, ZeitkontoDatabase.NAME)
            .addMigrations(*ZeitkontoDatabase.MIGRATIONS)
            // bewusst KEIN fallbackToDestructiveMigration()
            .build()

    @Provides
    @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("einstellungen") }

    @Provides
    @Singleton
    fun zeitgeber(): Zeitgeber = object : Zeitgeber {
        override fun jetzt(): Instant = Instant.now()
        override fun zone(): ZoneId = ZoneId.systemDefault()
    }

    @Provides
    @Singleton
    fun idGenerator(): IdGenerator = IdGenerator { UUID.randomUUID().toString() }

    @Provides
    @Singleton
    @AppScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** HTTP-Client nur für das selbst konfigurierte WebDAV-Ziel. */
    @Provides
    @Singleton
    fun httpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        // Keine Weiterleitung zwischen https und http (Zugangsdaten nie unverschlüsselt)
        .followSslRedirects(false)
        .build()

    @Provides
    @Singleton
    fun appInfo(): AppInfo {
        val geraet = listOf(Build.MANUFACTURER, Build.MODEL).distinct()
            .joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
            .let { if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else it }
        return AppInfo(BuildConfig.VERSION_NAME, geraet)
    }
}

/** Anwendungsweiter CoroutineScope (lebt so lange wie der Prozess). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun zeitbuchungen(impl: ZeitbuchungRepositoryImpl): ZeitbuchungRepository
    @Binds abstract fun abwesenheiten(impl: AbwesenheitRepositoryImpl): AbwesenheitRepository
    @Binds abstract fun konfiguration(impl: KonfigurationRepositoryImpl): KonfigurationRepository
    @Binds abstract fun konto(impl: KontoRepositoryImpl): KontoRepository
    @Binds abstract fun geheimnisse(impl: KeystoreGeheimnisSpeicher): GeheimnisSpeicher
    @Binds abstract fun schnellzugriff(impl: SystemAktualisierer): SchnellzugriffAktualisierer
}
