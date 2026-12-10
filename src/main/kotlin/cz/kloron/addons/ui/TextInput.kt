package cz.kloron.addons.ui

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component

/**
 * Text state for our own drawn search fields. Minecraft only delivers typed characters while a
 * real text field has focus, so this keeps an invisible EditBox and lets it do the editing.
 */
class TextInput(maxLength: Int) {
    private val box = EditBox(Minecraft.getInstance().font, 0, 0, 100, 10, Component.empty()).apply {
        setMaxLength(maxLength)
        setBordered(false)
    }

    var value: String
        get() = box.value
        set(v) { box.value = v }

    var focused: Boolean
        get() = box.isFocused
        set(v) { if (box.isFocused != v) box.isFocused = v }

    fun charTyped(event: CharacterEvent): Boolean = box.charTyped(event)
    fun keyPressed(event: KeyEvent): Boolean = box.keyPressed(event)
}
