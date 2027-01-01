package dev.jwigankow.patches.creators

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import dev.jwigankow.patches.shared.Constants

private const val ENUM_FILE_FORMAT = "Ljp/co/sony/ips/portalapp/transfer/EnumFileFormat;"
private const val ENUM_OBJECT_FORMAT_CODE =
    "Ljp/co/sony/ips/portalapp/ptpip/base/transaction/EnumObjectFormatCode;"

@Suppress("unused")
val enableHeifTransferPatch = bytecodePatch(
    name = "Enable HEIF image transfer",
    description = "Allows transferring 10-bit HEIF (.HIF) images and Remote Shooting HEIF postviews on Android devices.",
) {
    compatibleWith(Constants.COMPATIBILITY_CREATORS)

    execute {
        // 1. Allow HEIF in PTP canCopy() checks (pull item, pull file, push item).
        listOf(
            "PtpPullItem.canCopy" to PtpPullItemCanCopyFingerprint,
            "PtpPullFileToTransfer.canCopy" to PtpPullFileToTransferCanCopyFingerprint,
            "PtpPushItem.canCopy" to PtpPushItemCanCopyFingerprint,
        ).forEach { (label, fingerprint) ->
            fingerprint.method.apply {
                val instructions = implementation!!.instructions.toList()
                val getFormatIdx = instructions.indexOfFirst { instr ->
                    if (instr.opcode != Opcode.INVOKE_VIRTUAL) return@indexOfFirst false
                    val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                        ?: return@indexOfFirst false
                    ref.name == "getFileFormat" && ref.returnType == ENUM_FILE_FORMAT
                }
                if (getFormatIdx < 0 || getFormatIdx + 1 >= instructions.size) {
                    throw PatchException("Could not find getFileFormat() call in $label")
                }
                val moveResult = instructions[getFormatIdx + 1]
                if (moveResult.opcode != Opcode.MOVE_RESULT_OBJECT) {
                    throw PatchException("Expected move-result-object after getFileFormat() in $label")
                }
                val fmtReg = regName(this, (moveResult as OneRegisterInstruction).registerA)
                addInstructions(
                    getFormatIdx + 2,
                    """
                        sget-object t0, $ENUM_FILE_FORMAT->HEIF:$ENUM_FILE_FORMAT
                        if-ne $fmtReg, t0, :not_heif_copy
                        const/4 t0, 0x1
                        return t0
                        :not_heif_copy
                        nop
                    """,
                )
            }
        }

        // 2. Treat PTP_OFC_SONY_HEIF as copyable in legacy MtpItem.canCopy(),
        // while keeping the NON_TRANSFERABLE_DATA protection-status check intact.
        MtpItemCanCopyFingerprint.method.apply {
            val instructions = implementation!!.instructions.toList()
            val ordinalIdx = instructions.indexOfFirst { instr ->
                if (instr.opcode != Opcode.INVOKE_VIRTUAL) return@indexOfFirst false
                val ref = (instr as? ReferenceInstruction)?.reference as? MethodReference
                    ?: return@indexOfFirst false
                ref.definingClass == "Ljava/lang/Enum;" && ref.name == "ordinal"
            }
            if (ordinalIdx < 0 || ordinalIdx + 1 >= instructions.size) {
                throw PatchException("Could not find Enum.ordinal() call in MtpItem.canCopy")
            }
            val moveResult = instructions[ordinalIdx + 1]
            if (moveResult.opcode != Opcode.MOVE_RESULT) {
                throw PatchException("Expected move-result after Enum.ordinal() in MtpItem.canCopy")
            }
            val ordReg = regName(this, (moveResult as OneRegisterInstruction).registerA)
            addInstructions(
                ordinalIdx + 2,
                """
                    sget-object t0, $ENUM_OBJECT_FORMAT_CODE->PTP_OFC_SONY_HEIF:$ENUM_OBJECT_FORMAT_CODE
                    invoke-virtual { t0 }, Ljava/lang/Enum;->ordinal()I
                    move-result t0
                    if-ne $ordReg, t0, :not_mtp_heif
                    const/4 $ordReg, 0x2
                    :not_mtp_heif
                    nop
                """,
            )
        }

        // 3. Do not skip HEIF photos in Copy$CopyContentRunnable.prepareDownloadContent().
        CopyPrepareDownloadContentFingerprint.method.apply {
            val instructions = implementation!!.instructions.toList()
            val sgetIdx = instructions.indexOfFirst { instr ->
                if (instr.opcode != Opcode.SGET_OBJECT) return@indexOfFirst false
                val ref = (instr as? ReferenceInstruction)?.reference as? FieldReference
                    ?: return@indexOfFirst false
                ref.definingClass == ENUM_FILE_FORMAT && ref.name == "HEIF"
            }
            if (sgetIdx < 0) {
                throw PatchException("Could not find EnumFileFormat.HEIF sget-object in Copy.prepareDownloadContent")
            }
            val heifReg = regName(this, (instructions[sgetIdx] as OneRegisterInstruction).registerA)
            addInstruction(sgetIdx + 1, "const/4 $heifReg, 0x0")
        }

        // 4. Bypass JPEG SOI rejection on 2M screennails for RAW+HEIF images in MtpObjectDownloader.
        MtpObjectDownloaderProgressFingerprint.method.apply {
            val instructions = implementation!!.instructions.toList()
            val sgetIdx = instructions.indexOfFirst { instr ->
                if (instr.opcode != Opcode.SGET_OBJECT) return@indexOfFirst false
                val ref = (instr as? ReferenceInstruction)?.reference as? FieldReference
                    ?: return@indexOfFirst false
                ref.definingClass == ENUM_FILE_FORMAT && ref.name == "RAW"
            }
            if (sgetIdx < 0) {
                throw PatchException("Could not find EnumFileFormat.RAW sget-object in MtpObjectDownloader.onProgressChanged")
            }
            val rawReg = regName(this, (instructions[sgetIdx] as OneRegisterInstruction).registerA)
            addInstruction(sgetIdx + 1, "const/4 $rawReg, 0x0")
        }

        // 5. Do not discard .HIF postviews in PostviewDownloader.onSucceeded().
        PostviewDownloaderSucceededFingerprint.method.apply {
            val instructions = implementation!!.instructions.toList()
            val hifConstIdx = instructions.indexOfFirst { instr ->
                if (instr.opcode != Opcode.CONST_STRING && instr.opcode != Opcode.CONST_STRING_JUMBO) {
                    return@indexOfFirst false
                }
                val ref = (instr as? ReferenceInstruction)?.reference as? StringReference
                    ?: return@indexOfFirst false
                ref.string == ".HIF"
            }
            if (hifConstIdx < 0) {
                throw PatchException("Could not find \".HIF\" string in PostviewDownloader.onSucceeded")
            }
            val endIdx = minOf(instructions.size, hifConstIdx + 4)
            val moveResultIdx = (hifConstIdx + 1 until endIdx).firstOrNull { idx ->
                instructions[idx].opcode == Opcode.MOVE_RESULT
            } ?: throw PatchException("Could not find move-result after .HIF check in PostviewDownloader.onSucceeded")
            val resReg = regName(this, (instructions[moveResultIdx] as OneRegisterInstruction).registerA)
            addInstruction(moveResultIdx + 1, "const/4 $resReg, 0x0")
        }
    }
}
