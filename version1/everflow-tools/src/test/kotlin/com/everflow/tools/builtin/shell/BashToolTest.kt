package com.everflow.tools.builtin.shell

import com.everflow.tools.model.ToolResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase1-completion, Property 36: BashTool 危险命令拦截
class BashToolTest : FunSpec({

    // BashTool with allowDangerous = false (default)
    val bashTool = BashTool(allowDangerous = false)

    // --- Arb generators for dangerous commands matching each pattern ---

    // Pattern: rm\s+-rf\s+/
    val rmRfArb = arbitrary {
        val spaces1 = Arb.int(1..5).bind()
        val spaces2 = Arb.int(1..5).bind()
        val suffix = Arb.string(0..10, Codepoint.alphanumeric()).bind()
        "rm${" ".repeat(spaces1)}-rf${" ".repeat(spaces2)}/$suffix"
    }

    // Pattern: mkfs
    val mkfsArb = arbitrary {
        val suffix = Arb.element(
            "", ".ext4 /dev/sda1", ".xfs /dev/sdb", ".btrfs /dev/nvme0n1",
            " -t ext4 /dev/sda", ".vfat /dev/sdc1",
        ).bind()
        "mkfs$suffix"
    }

    // Pattern: :\(\)\{.*\|.*&\s*\}  (fork bomb)
    val forkBombArb = arbitrary {
        val innerContent = Arb.string(0..5, Codepoint.alphanumeric()).bind()
        ":(){${innerContent}|${innerContent}& }"
    }

    // Pattern: dd\s+.*of=/dev/
    val ddOfDevArb = arbitrary {
        val spaces = Arb.int(1..5).bind()
        val ifPart = Arb.element(
            "if=/dev/zero", "if=/dev/urandom", "if=/dev/random", "if=input.img",
        ).bind()
        val device = Arb.element("sda", "sdb", "nvme0n1", "vda", "xvda").bind()
        "dd${" ".repeat(spaces)}$ifPart of=/dev/$device"
    }

    // Pattern: chmod\s+-R\s+777\s+/
    val chmodArb = arbitrary {
        val spaces1 = Arb.int(1..5).bind()
        val spaces2 = Arb.int(1..5).bind()
        val spaces3 = Arb.int(1..5).bind()
        val suffix = Arb.string(0..10, Codepoint.alphanumeric()).bind()
        "chmod${" ".repeat(spaces1)}-R${" ".repeat(spaces2)}777${" ".repeat(spaces3)}/$suffix"
    }

    // Combined: pick from any dangerous pattern
    val dangerousCommandArb = Arb.choice(rmRfArb, mkfsArb, forkBombArb, ddOfDevArb, chmodArb)

    // **Validates: Requirements 13.2**
    test("Property 36: BashTool 危险命令拦截 — allowDangerous=false 时返回 Error") {
        checkAll(100, dangerousCommandArb) { command ->
            val result = bashTool.execute(mapOf("command" to command))

            result.shouldBeInstanceOf<ToolResult.Error>()
            result.code shouldBe "DANGEROUS_COMMAND"
        }
    }

    // **Validates: Requirements 13.2**
    test("Property 36: BashTool 危险命令拦截 — 危险命令嵌入更长命令中也应拦截") {
        checkAll(100, dangerousCommandArb, Arb.string(1..20, Codepoint.alphanumeric())) { dangerousCmd, prefix ->
            val command = "$prefix && $dangerousCmd"
            val result = bashTool.execute(mapOf("command" to command))

            result.shouldBeInstanceOf<ToolResult.Error>()
            result.code shouldBe "DANGEROUS_COMMAND"
        }
    }

    // **Validates: Requirements 13.2**
    test("Property 36: BashTool 危险命令拦截 — allowDangerous=true 时不拦截") {
        // Use custom patterns that match safe echo commands, to verify allowDangerous bypasses check
        val safeDangerousPatterns = listOf(Regex("""echo\s+hello"""))
        val permissiveTool = BashTool(
            dangerousPatterns = safeDangerousPatterns,
            allowDangerous = true,
            defaultTimeoutMs = 5_000,
        )

        checkAll(100, Arb.int(1..5)) { spaces ->
            val command = "echo${" ".repeat(spaces)}hello"
            val result = permissiveTool.execute(mapOf("command" to command))

            // Should NOT be blocked as dangerous — it should execute successfully
            if (result is ToolResult.Error) {
                result.code shouldNotBe "DANGEROUS_COMMAND"
            }
        }
    }
})
