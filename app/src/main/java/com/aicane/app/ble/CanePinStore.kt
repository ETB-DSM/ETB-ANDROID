package com.aicane.app.ble

/** 자동 재인증용 PIN 보관. 구현은 암호화 저장소여야 한다. */
interface CanePinStore {
    fun loadCanePin(address: String): String?
    fun saveCanePin(address: String, pin: String)
    fun clearCanePin()
}
