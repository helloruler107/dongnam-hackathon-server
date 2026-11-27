package com.eudero.maplib

/** 핀(사람 글·경고) 표시 상태(데이터). */
class PinOverlay {
    var pins: List<Pin> = emptyList()
    var onPinTap: ((Pin) -> Unit)? = null
}
