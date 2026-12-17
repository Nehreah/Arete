package com.renea.arete_social.data.mesh.sync

import com.renea.arete_social.data.local.room.entity.LedgerOperationEntity
import com.renea.arete_social.data.protocol.OperationEnvelope
import kotlinx.serialization.Serializable

/** Solo operaciones de gobierno; se excluyen publicaciones, archivos y material secreto de época. */
internal object PruebasAltaPrivada {
    const val SOLICITUD = "COMM_SYNC_JOIN_PROOF_REQ:"
    const val PAGINA = "COMM_SYNC_JOIN_PROOF_PAGE:"
    const val MAX_OPERACIONES_POR_PAGINA = 5
    val idOperacion = Regex("[0-9a-f]{64}")

    private val tipos = setOf(
        OperationEnvelope.TYPE_RULE_CHANGE,
        OperationEnvelope.TYPE_LEADER_DESIGNATE,
        OperationEnvelope.TYPE_LEADER_REVOKE,
        OperationEnvelope.TYPE_REVOKE_SUBTREE,
        OperationEnvelope.TYPE_OWNERSHIP_TRANSFER,
        OperationEnvelope.TYPE_HEIR_DESIGNATE,
        OperationEnvelope.TYPE_HEIR_CANCEL,
        OperationEnvelope.TYPE_CHECKPOINT,
        OperationEnvelope.TYPE_ADMIN_DESIGNATE,
        OperationEnvelope.TYPE_MODERATOR_DESIGNATE,
        OperationEnvelope.TYPE_ROLE_REVOKE,
        OperationEnvelope.TYPE_JOIN_ACCEPT,
        OperationEnvelope.TYPE_EXPEL,
        OperationEnvelope.TYPE_LEAVE,
        OperationEnvelope.TYPE_EPOCH_ROTATE
    )

    fun esPrueba(tipo: Short): Boolean = tipo in tipos
    val tiposPersistidos = tipos.map(Short::toInt)

    fun esPrueba(op: LedgerOperationEntity): Boolean =
        op.validationStatus == "CONFIRMED" && esPrueba(op.operationType.toShort())

    @Serializable
    data class Solicitud(val aprobacion: String, val despuesDe: String? = null)

    @Serializable
    data class Pagina(
        val aprobacion: String,
        val despuesDe: String?,
        val operaciones: List<String>,
        val hayMas: Boolean
    )
}
