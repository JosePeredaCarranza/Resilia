package com.resilia.app.ui.sos

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sos_alertas")
data class SosEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Int = 0,
    val codigoSeguimiento: String,
    val referencia: String,
    val incidente: String,
    val hayHeridos: String,
    val cantidadPersonas: String,
    val vulnerables: String,
    val horaEnvio: String
)

val SosEntity.resumen: String
    get() = "$incidente | Hay heridos: $hayHeridos"

@Dao
interface SosDao {
    @Insert
    suspend fun insertar(sos: SosEntity)

    @Update
    suspend fun actualizar(sos: SosEntity)

    @Delete
    suspend fun eliminar(sos: SosEntity)

    @Query("SELECT * FROM sos_alertas ORDER BY id DESC")
    fun listarTodas(): Flow<List<SosEntity>>
}

class SosRepository(
    private val dao: SosDao
) {
    fun listarTodas(): Flow<List<SosEntity>> = dao.listarTodas()

    suspend fun insertar(sos: SosEntity) {
        dao.insertar(sos)
    }

    suspend fun actualizar(sos: SosEntity) {
        dao.actualizar(sos)
    }

    suspend fun eliminar(sos: SosEntity) {
        dao.eliminar(sos)
    }
}