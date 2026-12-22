package dedeadend.killmyapps.data

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import dedeadend.killmyapps.model.PKGName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

@androidx.room3.Database(entities = [PKGName::class], version = 1, exportSchema = false)
abstract class Database : RoomDatabase() {
    abstract fun excludedPkgDao(): ExcludedPkgDao

    /** Synchronous bridges for existing background-thread Java callers. */
    fun getAllBlocking(): List<PKGName> = runBlocking { excludedPkgDao().getAll() }

    fun insertBlocking(pkgName: PKGName) = runBlocking { excludedPkgDao().insert(pkgName) }

    fun deleteBlocking(pkgName: PKGName) = runBlocking { excludedPkgDao().delete(pkgName) }

    fun replaceAllBlocking(pkgNames: List<PKGName>) = runBlocking {
        excludedPkgDao().replaceAll(pkgNames)
    }

    companion object {
        @JvmStatic
        fun create(context: Context): Database {
            val appContext = context.applicationContext
            val dbFile = appContext.getDatabasePath("database")
            dbFile.parentFile?.mkdirs()
            return Room.databaseBuilder(
                appContext,
                Database::class.java,
                dbFile.absolutePath
            )
                .setDriver(AndroidSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .build()
        }
    }
}
