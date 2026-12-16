package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.builtins.functions.CoreFunctions
import dev.rotalex.lutter.builtins.functions.ListFunctions
import dev.rotalex.lutter.builtins.functions.NumberFunctions
import dev.rotalex.lutter.builtins.functions.StringFunctions
import dev.rotalex.lutter.interpreter.eval.FunctionImpl
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.function.FunctionPrecedence
import dev.rotalex.lutter.schema.function.FunctionSpec
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The coverage gate as a Kotest spec, mirroring `BuiltinFunctionCoverageTest`
 * assertion for assertion.
 *
 * First file of the T2 migration inside `:core:builtins`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class BuiltinFunctionCoverageKotestTest :
    FunSpec({

        fun specs(): List<FunctionSpec> =
            ListFunctions.all +
                StringFunctions.all +
                NumberFunctions.all +
                CoreFunctions.all

        fun declaredImpls(): List<Pair<FunctionId, FunctionImpl>> =
            ListFunctions.impls +
                StringFunctions.impls +
                NumberFunctions.impls +
                CoreFunctions.impls

        fun seedSchema(): Schema<String, String, String, FunctionSpec, String> =
            Schema.build<String, String, String, FunctionSpec, String> {
                registerBuiltinFunctions()
            }

        val seedSet: List<String> =
            listOf(
                "core.coalesce",
                "core.isNull",
                "list.contains",
                "list.get",
                "list.isEmpty",
                "list.isNotEmpty",
                "list.size",
                "num.format",
                "num.toDouble",
                "str.contains",
                "str.isBlank",
                "str.length",
                "str.lowercase",
                "str.trim",
                "str.uppercase",
            )

        test("the seed set is the fifteen names the plan names") {
            val registered = seedSchema().functions.all().map { it.id.value }

            registered.sorted() shouldBe seedSet
        }

        test("every spec has an implementation") {
            val implemented = declaredImpls().map { it.first }.toSet()

            specs().forEach { spec ->
                (spec.id in implemented) shouldBe true
            }
        }

        test("no implementation is registered without a spec") {
            val declared = specs().map { it.id }.toSet()

            declaredImpls().forEach { (id) ->
                (id in declared) shouldBe true
            }
        }

        test("every spec reaches the schema and every implementation reaches the table") {
            val registered =
                seedSchema()
                    .functions
                    .all()
                    .map { it.id }
                    .toSet()
            val table = builtinFunctionImpls()

            specs().forEach { spec ->
                (spec.id in registered) shouldBe true
                (table[spec.id] != null) shouldBe true
            }
        }

        test("every template binds exactly the arguments its signature declares") {
            val placeholder = Regex("""\{(\d+)}""")
            specs().forEach { spec ->
                val used = placeholder.findAll(spec.kotlin.pattern).map { it.groupValues[1].toInt() }.toSet()
                used shouldBe spec.params.indices.toSet()
            }
        }

        test("every function is pure, which the MVP requires") {
            specs().forEach { spec ->
                spec.pure shouldBe true
            }
        }

        test("a template that needs a helper names it in its imports") {
            specs().filter { it.kotlin.imports.isNotEmpty() }.forEach { spec ->
                spec.kotlin.imports.forEach { symbol ->
                    (symbol.name in spec.kotlin.pattern) shouldBe true
                }
            }
        }

        test("a member read binds as an atom and nothing else does") {
            val atoms = specs().filter { it.kotlin.precedence == FunctionPrecedence.Atom }

            atoms.map { it.id.value }.sorted() shouldBe listOf("list.size", "str.length")
        }
    })
