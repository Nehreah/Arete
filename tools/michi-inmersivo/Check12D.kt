package com.renea.arete_social.domain.mesh
import com.renea.arete_social.domain.model.ProtocoloCanalesMesh
fun main() {
    var n = 0
    fun expect(v: Boolean) { check(v) { "check ${n+1}" }; n++ }
    val c = MichiPrivateChannel
    val now = 100_000L
    val p = PaqueteMesh("1234567890123456", c.ID, "remote", "local", "ENC:v4:${c.ID}:abc:def", 1, 0, now, "sig", "key")
    expect(c.accepts(p,"local","remote",now))
    for (bad in listOf(p.copy(id="x"),p.copy(id="x".repeat(65)),p.copy(chatId="general"),p.copy(remitenteId="other"),p.copy(destinatarioId=null),p.copy(destinatarioId="other"),p.copy(ttl=0),p.copy(ttl=2),p.copy(saltosRealizados=1),p.copy(timestamp=now+1),p.copy(timestamp=now-c.TTL_MS),p.copy(timestamp=0),p.copy(contenido="plain"),p.copy(contenido="ENC:v3:x:y"),p.copy(contenido="ENC:v4:other:x:y"),p.copy(contenido=p.contenido+"x".repeat(c.MAX_WIRE)),p.copy(firma=null),p.copy(firma=""),p.copy(firma="x".repeat(257)),p.copy(clavePublicaRemitente=null),p.copy(clavePublicaRemitente="x".repeat(513)))) expect(!c.accepts(bad,"local","remote",now))
    for (offset in -100L..c.TTL_MS+100) expect(c.accepts(p,"local","remote",now+offset)==(offset in 0 until c.TTL_MS))
    expect(c.localTransport("wifi")); expect(c.localTransport("ble")); expect(!c.localTransport("internet")); expect(!c.localTransport("unknown"))
    expect(c.verifiedEncryption("verificado")); expect(c.verifiedEncryption("oficial")); expect(!c.verifiedEncryption("mesh_no_verificada")); expect(!c.verifiedEncryption(null))
    expect(!c.owners("local","local")); expect(!c.owners("","remote")); expect(!c.owners("a|b","remote")); expect(ProtocoloCanalesMesh.esCanalP2P(c.ID))
    var allowed = true
    val lease = MichiPrivateLease("local","remote",now){allowed}
    expect(lease.live(now)); expect(lease.claim("first",now)); expect(!lease.claim("first",now))
    repeat(c.MAX_FRAMES-1){expect(lease.claim("id$it",now))}; expect(!lease.claim("overflow",now))
    allowed=false; expect(!lease.live(now)); allowed=true; expect(!lease.live(now))
    val expired = MichiPrivateLease("local","remote",now){true}; expect(expired.live(now+c.MAX_SESSION_MS-1)); expect(!expired.live(now+c.MAX_SESSION_MS))
    val rollback = MichiPrivateLease("local","remote",now){true}; expect(rollback.live(now+100)); expect(!rollback.live(now+99)); expect(!rollback.live(now+101))
    val closed = MichiPrivateLease("local","remote",now){true}; closed.close(); expect(!closed.live(now))
    expect(!MichiPrivateLease("local","remote",now){error("denied")}.live(now))
    println("FASE 12D: $n comprobaciones de política de canal y sesión superadas")
}
