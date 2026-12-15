package dev.rotalex.lutter.schema.types

import dev.rotalex.lutter.model.doc.FieldDecl
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.SchemaBuildException
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.registry.DuplicateKeyException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The types surface as a Kotest spec, mirroring `TypeRegistryTest`
 * assertion for assertion.
 *
 * Sixth file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class TypeRegistryKotestTest :
    FunSpec({

        val alignSpec: EnumTypeSpec =
            EnumTypeSpec(
                id = TypeId("Align"),
                entries =
                    listOf(
                        EnumEntrySpec("Start", KotlinSymbol("androidx.compose.ui", "Alignment.Start")),
                        EnumEntrySpec("Center", KotlinSymbol("androidx.compose.ui", "Alignment.Center")),
                    ),
            )

        val userSpec: ObjectTypeSpec =
            ObjectTypeSpec(
                id = TypeId("User"),
                fields =
                    listOf(
                        FieldDecl(PropertyKey("name"), TypeRef.Str),
                        FieldDecl(PropertyKey("age"), TypeRef.Int32),
                    ),
            )

        val icons: IconSet =
            IconSet(
                name = "core",
                icons =
                    mapOf("Home" to KotlinSymbol("androidx.compose.material.icons", "Icons.Filled.Home")),
            )

        fun registry(): TypeRegistry =
            TypeRegistryBuilder()
                .apply {
                    register(alignSpec)
                    register(userSpec)
                    iconSet(icons)
                }.build()

        test("typed getters return each kind under its own id") {
            val types =
                registry()

            types.enumType(TypeId("Align")) shouldBeSameInstanceAs alignSpec
            types.objectType(TypeId("User")) shouldBeSameInstanceAs userSpec
            types.iconSet("core") shouldBeSameInstanceAs icons
        }

        test("a getter for the wrong kind returns null instead of casting") {
            val types =
                registry()

            types.enumType(TypeId("User")) shouldBe null
            types.objectType(TypeId("Align")) shouldBe null
        }

        test("an enum and an object never share an id") {
            val failure =
                shouldThrow<DuplicateKeyException> {
                    TypeRegistryBuilder().apply {
                        register(alignSpec)
                        register(ObjectTypeSpec(TypeId("Align"), emptyList()))
                    }
                }

            ("Align" in failure.message.orEmpty()) shouldBe true
        }

        test("two icon sets on one name fail naming it") {
            shouldThrow<DuplicateKeyException> {
                TypeRegistryBuilder().apply {
                    iconSet(icons)
                    iconSet(icons)
                }
            }
        }

        test("an icon resolves to its symbol and a missing one to null") {
            icons["Home"] shouldBe
                KotlinSymbol("androidx.compose.material.icons", "Icons.Filled.Home")
            icons["Missing"] shouldBe null
        }

        test("the joint registers the spec under its own id") {
            val schema: TypeSchema<String, String, String, String> =
                Schema.build<String, String, String, String, TypeSpec> {
                    type(alignSpec)
                    type(userSpec)
                }

            schema.types.require(TypeId("Align")) shouldBeSameInstanceAs alignSpec
            schema.types.require(TypeId("User")) shouldBeSameInstanceAs userSpec
            schema.types.all() shouldBe listOf(alignSpec, userSpec)
        }

        test("two specs on one key fail naming the key and the registry") {
            val failure =
                shouldThrow<SchemaBuildException> {
                    Schema.build<String, String, String, String, TypeSpec> {
                        type(alignSpec)
                        type(alignSpec)
                    }
                }

            ("Align" in failure.message.orEmpty()) shouldBe true
            ("types" in failure.message.orEmpty()) shouldBe true
        }

        test("an unknown type fails at read time") {
            val types =
                registry()

            types.enumType(TypeId("Missing")) shouldBe null
            shouldThrow<NoSuchElementException> {
                types.types.require(TypeId("Missing"))
            }
        }
    })
