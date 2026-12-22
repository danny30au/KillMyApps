package dedeadend.killmyapps.data

import androidx.room3.Dao
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import dedeadend.killmyapps.model.PKGName

@Dao
interface ExcludedPkgDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(pkgName: PKGName)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(pkgNames: List<PKGName>)

    @Delete
    suspend fun delete(pkgName: PKGName)

    @Query("DELETE FROM excludedPkg")
    suspend fun deleteAll()

    @Query("SELECT * FROM excludedPkg")
    suspend fun getAll(): List<PKGName>

    @Transaction
    suspend fun replaceAll(pkgNames: List<PKGName>) {
        deleteAll()
        if (pkgNames.isNotEmpty()) {
            insertAll(pkgNames)
        }
    }
}
