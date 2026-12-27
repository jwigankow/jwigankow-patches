package dev.jwigankow.patches.sync.core

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal fun MethodReference.toMethodSignature(): String =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

internal fun MutableMethod.indexOfFieldAccess(
    opcode: Opcode,
    definingClass: String,
    name: String,
    type: String,
): Int {
    val instructions = implementation!!.instructions
    val idx = instructions.indexOfFirst { insn ->
        insn.opcode == opcode &&
            ((insn as? ReferenceInstruction)?.reference as? FieldReference)?.let { ref ->
                ref.definingClass == definingClass && ref.name == name && ref.type == type
            } == true
    }
    if (idx < 0) {
        throw PatchException("Field access $opcode $definingClass->$name:$type not found in ${this.definingClass}->${this.name}")
    }
    return idx
}

internal fun MutableMethod.indexOfStringConst(value: String, startIndex: Int = 0): Int {
    val instructions = implementation!!.instructions
    for (i in startIndex until instructions.size) {
        val insn = instructions[i]
        if (insn.opcode == Opcode.CONST_STRING || insn.opcode == Opcode.CONST_STRING_JUMBO) {
            val ref = (insn as? ReferenceInstruction)?.reference as? StringReference
            if (ref?.string == value) {
                return i
            }
        }
    }
    throw PatchException("String constant \"$value\" not found in $definingClass->$name from index $startIndex")
}

internal fun MutableMethod.indexOfMethodCall(
    definingClass: String? = null,
    name: String? = null,
    returnType: String? = null,
    startIndex: Int = 0,
): Int {
    val instructions = implementation!!.instructions
    for (i in startIndex until instructions.size) {
        val ref = (instructions[i] as? ReferenceInstruction)?.reference as? MethodReference ?: continue
        if (definingClass != null && ref.definingClass != definingClass) continue
        if (name != null && ref.name != name) continue
        if (returnType != null && ref.returnType != returnType) continue
        return i
    }
    throw PatchException(
        "Method call ($definingClass->$name:$returnType) not found in ${this.definingClass}->${this.name} from index $startIndex",
    )
}

internal fun MutableMethod.indexOfOpcode(opcode: Opcode, startIndex: Int = 0): Int {
    val instructions = implementation!!.instructions
    for (i in startIndex until instructions.size) {
        if (instructions[i].opcode == opcode) {
            return i
        }
    }
    throw PatchException("Opcode $opcode not found in $definingClass->$name from index $startIndex")
}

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
    val method = RedditApplicationOnCreateFingerprint.method
    val instructions = method.implementation!!.instructions
    val initIdx = instructions.indexOfFirst { insn ->
        val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference
        ref?.definingClass == FOLDABLE_STATE_CLASS && ref.name == "init"
    }
    val insertIdx = if (initIdx >= 0) {
        initIdx + 1
    } else {
        method.indexOfOpcode(Opcode.INVOKE_SUPER) + 1
    }
    method.addInstruction(
        insertIdx,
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
