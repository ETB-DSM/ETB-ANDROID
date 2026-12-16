package com.aicane.app.ble

/** 지팡이로 전송하는 길안내 명령. [wire]가 실제 전송되는 UTF-8 문자열이다. */
enum class CaneCommand(val wire: String) {
    STRAIGHT("STRAIGHT"),
    PREP_LEFT("PREP_LEFT"),
    PREP_RIGHT("PREP_RIGHT"),
    LEFT("LEFT"),
    RIGHT("RIGHT"),
    STOP("STOP"),
}
