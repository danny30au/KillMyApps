package dedeadend.killmyapps.data;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

import dedeadend.killmyapps.model.PKGName;

@Dao
public interface excludedPkgDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(PKGName pkgName);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<PKGName> pkgNames);

    @Delete
    void delete(PKGName pkgName);

    @Query("DELETE FROM excludedPkg")
    void deleteAll();

    @Query("SELECT * FROM excludedPkg")
    List<PKGName> getAll();
}
