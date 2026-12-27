package dev.jwigankow.patches.sync.core

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal fun MethodReference.toMethodSignature(): String =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

internal fun appendStringResource(name: String, value: String) {
    resourceXml("res/values/strings.xml").use { strings ->
        strings.root.appendChild("string") {
            setAttribute("name", name)
            text = value
        }
    }
}

internal fun appendStringArrayResource(name: String, items: List<String>) {
    resourceXml("res/values/arrays.xml").use { arrays ->
        arrays.root.appendChild("string-array") {
            setAttribute("name", name)
            items.forEach { itemValue ->
                appendChild("item") {
                    text = itemValue
                }
            }
        }
    }
}

internal fun preferenceSetVisibleSignature(): String =
    PreferenceSetVisibleFingerprint.originalMethod.let {
        "${it.definingClass}->${it.name}(Z)V"
    }

internal fun registerExtensionInOnCreate(extensionClass: String) {
    RedditApplicationOnCreateFingerprint.method.addInstruction(
        2,
        "invoke-static {}, $extensionClass->ensureRegistered()V",
    )
}

internal fun hidePreferenceOnNonFoldables(
    method: MutableMethod,
    findPrefSig: String,
    setVisibleSig: String,
    prefKey: String,
) {
    val instructions = method.implementation!!.instructions
    val returnIndex = instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID }
    require(returnIndex >= 0) { "No return-void instruction found in ${method.name}" }
    method.addInstructions(
        returnIndex,
        """
            const-string t0, "$prefKey"
            invoke-virtual { p0, t0 }, $findPrefSig
            move-result-object t0
            if-eqz t0, :skip_hide_$prefKey
            invoke-static {}, $FOLDABLE_STATE_CLASS->isFoldableDevice()Z
            move-result t1
            if-nez t1, :skip_hide_$prefKey
            const/4 t1, 0x0
            invoke-virtual { t0, t1 }, $setVisibleSig
            :skip_hide_$prefKey
            nop
        """,
    )
}
