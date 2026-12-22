package dedeadend.killmyapps.model

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "excludedPkg")
data class PKGName(
    @PrimaryKey
    val name: String
)
