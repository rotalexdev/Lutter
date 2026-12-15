package dev.rotalex.lutter.schema.migration

import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

/**
 * The migration chain as a Kotest spec, mirroring `SpecMigrationTest`
 * assertion for assertion.
 *
 * Eleventh file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SpecMigrationKotestTest :
    FunSpec({

        val textType: ComponentType =
            ComponentType("m3.Text")

        fun renameLabel(
            from: Int = 1,
            to: Int = from + 1,
        ): SpecMigration =
            SpecMigration(textType, from = from, to = to) { node ->
                val label =
                    node.props[PropertyKey("label")] ?: return@SpecMigration node
                node.copy(
                    props = node.props - PropertyKey("label") + (PropertyKey("text") to label),
                )
            }

        fun node(type: ComponentType = textType): Node =
            Node(
                id = NodeId("n1"),
                type = type,
                props = mapOf(PropertyKey("label") to PropertyValue.Const(Value.Str("hi"))),
            )

        test("one step renames the property and keeps the value") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel()))

            val migrated =
                registry.migrate(node(), from = 1, to = 2)

            migrated.props shouldBe
                mapOf(PropertyKey("text") to PropertyValue.Const(Value.Str("hi")))
            migrated.id shouldBe NodeId("n1")
        }

        test("a gap migrates as an ordered chain") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel(from = 1), renameLabel(from = 2)))

            registry.plan(textType, from = 1, to = 3).size shouldBe 2
            val migrated =
                registry.migrate(node(), from = 1, to = 3)

            (PropertyKey("text") in migrated.props) shouldBe true
        }

        test("no gap means no steps and the node untouched") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel()))

            registry.plan(textType, from = 2, to = 2) shouldBe emptyList()
            registry.migrate(node(), from = 2, to = 2).props shouldBe node().props
        }

        test("a step spanning two versions fails naming the component") {
            val failure =
                shouldThrow<IllegalArgumentException> {
                    SpecMigration(textType, from = 1, to = 3) { it }
                }

            ("m3.Text" in failure.message.orEmpty()) shouldBe true
        }

        test("two steps from one origin fail naming both") {
            val failure =
                shouldThrow<IllegalArgumentException> {
                    SpecMigrationRegistry(listOf(renameLabel(), renameLabel()))
                }

            ("m3.Text" in failure.message.orEmpty()) shouldBe true
            ("1" in failure.message.orEmpty()) shouldBe true
        }

        test("a gap with no step fails naming the missing hop") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel(from = 2)))

            val failure =
                shouldThrow<NoSuchElementException> {
                    registry.plan(textType, from = 1, to = 3)
                }

            ("m3.Text" in failure.message.orEmpty()) shouldBe true
        }

        test("a backwards plan fails instead of unapplying") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel()))

            shouldThrow<IllegalArgumentException> {
                registry.plan(textType, from = 2, to = 1)
            }
        }

        test("a node of an unmigrated type fails naming its gap") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel()))

            shouldThrow<NoSuchElementException> {
                registry.migrate(node(ComponentType("core.Column")), from = 1, to = 2)
            }
        }

        test("latest is one past the highest step, and absent for a type with no steps") {
            val registry =
                SpecMigrationRegistry(
                    listOf(
                        renameLabel(from = 1),
                        renameLabel(from = 2),
                        SpecMigration(ComponentType("core.Column"), 1, 2) { it },
                    ),
                )

            registry.latest(textType) shouldBe 3
            registry.latest(ComponentType("core.Column")) shouldBe 2
            registry.latest(ComponentType("m3.Button")) shouldBe null
        }

        test("latest is the version a full plan from one reaches") {
            val registry =
                SpecMigrationRegistry(listOf(renameLabel(from = 1), renameLabel(from = 2)))

            val destination =
                registry.latest(textType).shouldNotBeNull()
            val steps =
                registry.plan(textType, from = 1, to = destination)

            steps.map { it.from } shouldBe listOf(1, 2)
            steps.last().to shouldBe destination
        }
    })
