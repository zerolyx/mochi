package com.mochi.ledger.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.mochiSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mochi_settings",
    produceMigrations = { context ->
        listOf(
            SharedPreferencesMigration(
                context = context,
                sharedPreferencesName = "mochi_prefs",
                keysToMigrate = setOf(
                    "external_backup_tree",
                    "external_backup_status",
                ),
            ),
        )
    },
)

/**
 * 统一托管异步 Preferences DataStore 配置，避免 UI 或主线程直接阻塞读写 SharedPreferences。
 *
 * Phase 1 先接管外部备份目录与状态（含从旧 mochi_prefs 的无损一次性迁移），
 * 其余偏好键将在 Phase 4 MochiViewModel 退役时整体迁入。
 */
@Singleton
class MochiPreferencesDataSource @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val dataStore: DataStore<Preferences> = context.applicationContext.mochiSettingsDataStore

    val externalBackupTree: Flow<String?> = dataStore.data.map { it[KEY_EXTERNAL_BACKUP_TREE] }
    val externalBackupStatus: Flow<String?> = dataStore.data.map { it[KEY_EXTERNAL_BACKUP_STATUS] }
    val legacyPrefsMigrated: Flow<Boolean> = dataStore.data.map { it[KEY_LEGACY_PREFS_MIGRATED] ?: false }

    suspend fun setExternalBackupTree(uri: String) {
        dataStore.edit { it[KEY_EXTERNAL_BACKUP_TREE] = uri }
    }

    suspend fun setExternalBackupStatus(status: String) {
        dataStore.edit { it[KEY_EXTERNAL_BACKUP_STATUS] = status }
    }

    suspend fun updateExternalBackupResult(treeUri: String, status: String) {
        dataStore.edit {
            it[KEY_EXTERNAL_BACKUP_TREE] = treeUri
            it[KEY_EXTERNAL_BACKUP_STATUS] = status
        }
    }

    suspend fun markLegacyPrefsMigrated() {
        dataStore.edit { it[KEY_LEGACY_PREFS_MIGRATED] = true }
    }

    companion object {
        private val KEY_EXTERNAL_BACKUP_TREE = stringPreferencesKey("external_backup_tree")
        private val KEY_EXTERNAL_BACKUP_STATUS = stringPreferencesKey("external_backup_status")
        private val KEY_LEGACY_PREFS_MIGRATED = booleanPreferencesKey("legacy_prefs_migrated")
    }
}
