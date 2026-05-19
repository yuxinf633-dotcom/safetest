package com.netclass.library.client.session;

/**
 * Client-side Kerberos session state: tickets, session keys and protocol trace cache.
 */
public final class KerberosSession {

    private volatile String lastAsRepJson;
    private volatile String sessionUserId;
    private volatile String ticketTgt;
    private volatile byte[] kcTgs;
    private volatile String ticketSt;
    private volatile byte[] kcV;
    private volatile int userLevel;
    private volatile long tgtExpireAtMillis;
    private volatile long stExpireAtMillis;

    private volatile String wireAsEncPartB64;
    private volatile String wireTgsAuthenticatorB64;
    private volatile String wireTgsEncPartB64;
    private volatile String wireApAuthenticatorB64;
    private volatile String wireApBusinessPayloadB64;
    private volatile String wireApRepEncResponseB64;

    public void clear() {
        lastAsRepJson = null;
        sessionUserId = null;
        ticketTgt = null;
        kcTgs = null;
        ticketSt = null;
        kcV = null;
        userLevel = 0;
        tgtExpireAtMillis = 0L;
        stExpireAtMillis = 0L;
        wireAsEncPartB64 = null;
        wireTgsAuthenticatorB64 = null;
        wireTgsEncPartB64 = null;
        wireApAuthenticatorB64 = null;
        wireApBusinessPayloadB64 = null;
        wireApRepEncResponseB64 = null;
    }

    public String lastAsRepJson() {
        return lastAsRepJson;
    }

    public void setLastAsRepJson(String lastAsRepJson) {
        this.lastAsRepJson = lastAsRepJson;
    }

    public String sessionUserId() {
        return sessionUserId;
    }

    public void setSessionUserId(String sessionUserId) {
        this.sessionUserId = sessionUserId;
    }

    public String ticketTgt() {
        return ticketTgt;
    }

    public void setTicketTgt(String ticketTgt) {
        this.ticketTgt = ticketTgt;
    }

    public byte[] kcTgs() {
        return kcTgs;
    }

    public void setKcTgs(byte[] kcTgs) {
        this.kcTgs = kcTgs;
    }

    public String ticketSt() {
        return ticketSt;
    }

    public void setTicketSt(String ticketSt) {
        this.ticketSt = ticketSt;
    }

    public byte[] kcV() {
        return kcV;
    }

    public void setKcV(byte[] kcV) {
        this.kcV = kcV;
    }

    public int userLevel() {
        return userLevel;
    }

    public void setUserLevel(int userLevel) {
        this.userLevel = userLevel;
    }

    public long tgtExpireAtMillis() {
        return tgtExpireAtMillis;
    }

    public void setTgtExpireAtMillis(long tgtExpireAtMillis) {
        this.tgtExpireAtMillis = tgtExpireAtMillis;
    }

    public long stExpireAtMillis() {
        return stExpireAtMillis;
    }

    public void setStExpireAtMillis(long stExpireAtMillis) {
        this.stExpireAtMillis = stExpireAtMillis;
    }

    public String wireAsEncPartB64() {
        return wireAsEncPartB64;
    }

    public void setWireAsEncPartB64(String wireAsEncPartB64) {
        this.wireAsEncPartB64 = wireAsEncPartB64;
    }

    public String wireTgsAuthenticatorB64() {
        return wireTgsAuthenticatorB64;
    }

    public void setWireTgsAuthenticatorB64(String wireTgsAuthenticatorB64) {
        this.wireTgsAuthenticatorB64 = wireTgsAuthenticatorB64;
    }

    public String wireTgsEncPartB64() {
        return wireTgsEncPartB64;
    }

    public void setWireTgsEncPartB64(String wireTgsEncPartB64) {
        this.wireTgsEncPartB64 = wireTgsEncPartB64;
    }

    public String wireApAuthenticatorB64() {
        return wireApAuthenticatorB64;
    }

    public void setWireApAuthenticatorB64(String wireApAuthenticatorB64) {
        this.wireApAuthenticatorB64 = wireApAuthenticatorB64;
    }

    public String wireApBusinessPayloadB64() {
        return wireApBusinessPayloadB64;
    }

    public void setWireApBusinessPayloadB64(String wireApBusinessPayloadB64) {
        this.wireApBusinessPayloadB64 = wireApBusinessPayloadB64;
    }

    public String wireApRepEncResponseB64() {
        return wireApRepEncResponseB64;
    }

    public void setWireApRepEncResponseB64(String wireApRepEncResponseB64) {
        this.wireApRepEncResponseB64 = wireApRepEncResponseB64;
    }
}
