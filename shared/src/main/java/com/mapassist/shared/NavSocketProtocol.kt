package com.mapassist.shared

object NavSocketProtocol {

    fun encode(instruction: NavInstruction): String = NavControlProtocol.encodeInstruction(instruction)

    fun decode(json: String): NavInstruction? = NavControlProtocol.decodeInstruction(json)
}
