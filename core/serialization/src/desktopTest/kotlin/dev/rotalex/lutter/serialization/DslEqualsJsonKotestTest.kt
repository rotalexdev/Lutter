package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.doc.Persistence
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.SlotDecl
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.ThemeId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * DSL against wire text as a Kotest spec, mirroring
 * `DslEqualsJsonTest` assertion for assertion: a document written
 * by hand as wire text and a document written by the builder DSL
 * are the same document.
 *
 * Eleventh file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class DslEqualsJsonKotestTest :
    FunSpec({

        fun unsortedKeyPaths(
            element: JsonElement,
            path: String,
        ): List<String> =
            when (element) {
                is JsonObject -> {
                    buildList {
                        val keys = element.keys.toList()
                        if (keys != keys.sorted()) add("$path: ${keys.joinToString(", ")}")
                        for ((key, value) in element) addAll(unsortedKeyPaths(value, "$path/$key"))
                    }
                }

                is JsonArray -> {
                    element.flatMapIndexed { index, value -> unsortedKeyPaths(value, "$path[$index]") }
                }

                else -> {
                    emptyList()
                }
            }

        fun renderDocument(document: UiDocument): String =
            buildString {
                append("meta          ").append(document.meta).append('\n')
                append("app           ").append(document.app.packageName)
                append(" startPage=").append(document.app.startPage).append('\n')
                append("pages         ").append(
                    document.pages.values
                        .sortedBy { it.id.value }
                        .joinToString(" | "),
                )
                append('\n')
                append("components    ").append(document.components).append('\n')
                append("appState      ").append(document.appState).append('\n')
                append("dataModels    ").append(document.dataModels).append('\n')
                append("enums         ").append(document.enums).append('\n')
                append("hostFunctions ").append(document.hostFunctions).append('\n')
                append("themes        ").append(document.themes).append('\n')
                append("theme         ").append(document.theme).append('\n')
                append("resources     ").append(document.resources).append('\n')
                append("nodes\n")
                for (id in document.nodes.ids()) {
                    append("  ").append(document.nodes.require(id)).append('\n')
                }
            }

        fun decodeOrFail(
            bytes: ByteArray,
            what: String,
        ): UiDocument =
            try {
                JsonDocumentCodec.decode(bytes).document
            } catch (failure: SerializationException) {
                throw AssertionError("$what: ${failure.message}\n\n${bytes.decodeToString()}")
            }

        test("the hand-written envelope and the DSL build the same document") {
            val handDecoded =
                decodeOrFail(
                    specHandWrittenEnvelope.encodeToByteArray(),
                    "the hand-written envelope did not decode",
                )

            handDecoded.pages.size shouldBe 2
            handDecoded.nodes.size shouldBe 9
            handDecoded.components.containsKey(ComponentDeclId("c_card")) shouldBe true
            handDecoded.nodes
                .require(NodeId("n_home_root"))
                .props.keys
                .map { it.value }
                .toSet() shouldBe
                setOf("spacing")
            handDecoded.appState.map { it.id.value } shouldBe listOf("s_session")
            handDecoded.dataModels.keys
                .map { it.value }
                .toSet() shouldBe setOf("d_account", "d_empty")
            handDecoded.enums.keys
                .map { it.value }
                .toSet() shouldBe setOf("Role")
            handDecoded.hostFunctions.map { it.name } shouldBe listOf("fetchAccount", "logEvent")
            handDecoded.themes.keys
                .map { it.value }
                .toSet() shouldBe setOf("t_brand")
            handDecoded.theme?.value shouldBe "t_brand"
            handDecoded.resources.keys
                .map { it.value }
                .toSet() shouldBe setOf("r_greeting")

            val dsl =
                dslBuilt()

            dsl shouldBe handDecoded
        }

        test("a document the DSL built survives the engine codec") {
            val built =
                dslBuilt()
            val decoded =
                decodeOrFail(
                    JsonDocumentCodec.encode(built),
                    "the codec could not read back what it had just written",
                )

            decoded shouldBe built
        }

        test("the encoding is canonical and the same document writes the same bytes") {
            val built =
                dslBuilt()
            val first =
                JsonDocumentCodec.encode(built)
            val second =
                JsonDocumentCodec.encode(built)

            first.contentEquals(second) shouldBe true

            val text =
                first.decodeToString()
            val unsorted =
                unsortedKeyPaths(LutterJson.parseToJsonElement(text), "envelope")

            unsorted.isEmpty() shouldBe true
            text.endsWith("}\n") shouldBe true
            ('\t' !in text && '\r' !in text) shouldBe true
            (text.lines().all { line -> line.takeWhile { it == ' ' }.length % 2 == 0 }) shouldBe true
            (text.lines().all { line -> line == line.trimEnd() }) shouldBe true
        }
    })

private fun dslBuilt(): UiDocument =
    buildDocument(
        name = "HandWritten",
        packageName = "com.example.dual",
        startPage = PageId("p_home"),
        theme = ThemeId("t_brand"),
    ) {
        page(name = "Home", route = "/home", id = PageId("p_home"), state = listOf(specLabelState)) {
            node("core.Column", id = NodeId("n_home_root")) {
                prop("spacing", Value.Dp(8f))
                modifier("layout.padding", mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(16f))))
                slot(
                    "children",
                    listOf(
                        node("m3.Text", id = NodeId("n_greeting"), name = "Greeting") {
                            prop("text", Value.Str("Hello"))
                        },
                        node("m3.Text", id = NodeId("n_live")) {
                            computed("text", Expr.Ref(RefTarget.State(StateId("s_label"))))
                        },
                        node("m3.Button", id = NodeId("n_action")) {
                            event("onClick", specSetLabelOnClick)
                            slot(
                                "content",
                                listOf(
                                    node("m3.Text", id = NodeId("n_action_label")) {
                                        prop("text", Value.Str("Tap"))
                                    },
                                ),
                            )
                        },
                    ),
                )
            }
        }
        page(name = "Settings", route = "/settings", id = PageId("p_settings"), state = listOf(specEnabledState)) {
            node("core.Column", id = NodeId("n_settings_root")) {
                prop("spacing", Value.Dp(12f))
                slot(
                    "children",
                    listOf(
                        node("m3.Text", id = NodeId("n_settings_title")) {
                            prop("text", Value.Str("Settings"))
                        },
                    ),
                )
            }
        }
        component(
            id = ComponentDeclId("c_card"),
            name = "Card",
            params = listOf(ParamDecl(name = ParamName("title"), type = TypeRef.Str)),
            slots = listOf(SlotDecl(name = SlotName("content"))),
        ) {
            node("core.Column", id = NodeId("n_card_root")) {
                computed("title", Expr.Ref(RefTarget.Param(ParamName("title"))))
                slot(
                    "children",
                    listOf(
                        node("m3.Text", id = NodeId("n_card_body")) {
                            prop("text", Value.Str("Body"))
                        },
                    ),
                )
            }
        }
        appState(listOf(specSessionState))
        dataModel("d_account", "Account") {
            field("id", TypeRef.Str)
            field("age", TypeRef.Nullable(TypeRef.Int32))
        }
        dataModel("d_empty", "Empty")
        enumType("Role", "Role") {
            entry("Admin")
            entry("Guest")
        }
        hostFunction("fetchAccount", TypeRef.Object(TypeId("d_account"))) {
            param("accountId", TypeRef.Str)
        }
        hostFunction("logEvent", null, suspend = true) {
            param("message", TypeRef.Str)
        }
        theme("t_brand", "Brand") {
            color("primary", ColorArgb.parse("#FF6200EE"), ColorArgb.parse("#FFBB86FC"))
            typography("body", mapOf(PropertyKey("fontSize") to Value.Sp(14f)))
            shape("small", mapOf(PropertyKey("radius") to Value.Dp(4f)))
            dimension("md.spacing.medium", Value.Dp(16f))
            custom("brand.accent", Value.Color(ColorArgb.parse("#FFFFBB33")))
        }
        resource("r_greeting", "Greeting", ResourceKind.String) {
            variant(setOf(Qualifier.Locale("en")), ResourceSource.Text("Hello"))
            variant(emptySet(), ResourceSource.Text("Hola"))
        }
    }

/** The page state the greeting reads and the button's handler writes. */
private val specLabelState: StateDecl =
    StateDecl(
        id = StateId("s_label"),
        name = "label",
        type = TypeRef.Str,
        initial = Value.Str("Live"),
    )

/** The settings page's own state, so a second `StateDecl` shape is on the wire as well. */
private val specEnabledState: StateDecl =
    StateDecl(
        id = StateId("s_enabled"),
        name = "enabled",
        type = TypeRef.Bool,
        initial = Value.Bool(true),
    )

/**
 * App-scoped state, and the one declaration here that carries every defaulted field a value.
 *
 * `persistence` is what makes this the third `StateDecl` shape on the wire rather than a third
 * copy of the first: `Persistence` is a sealed union, so setting it writes a discriminated object
 * where the other two declarations write nothing at all.
 */
private val specSessionState: StateDecl =
    StateDecl(
        id = StateId("s_session"),
        name = "session",
        type = TypeRef.Str,
        initial = Value.Str("anon"),
        persistence = Persistence.Saveable,
    )

/** One step, so the handler's arguments carry both arms of the property union. */
private val specSetLabelOnClick: ActionSequence =
    ActionSequence(
        listOf(
            ActionStep(
                action = ActionId("state.set"),
                args =
                    mapOf(
                        PropertyKey("target") to PropertyValue.Computed(Expr.Ref(RefTarget.State(StateId("s_label")))),
                        PropertyKey("value") to PropertyValue.Const(Value.Str("Tapped")),
                    ),
            ),
        ),
    )

private val specHandWrittenEnvelope: String =
    """
    {
      "format": "lutter.ui-document",
      "formatVersion": 1,
      "schemaVersion": 2,
      "payload": {
        "app": {
          "packageName": "com.example.dual",
          "startPage": "p_home"
        },
        "appState": [
          {
            "id": "s_session",
            "name": "session",
            "type": {"type": "str"},
            "initial": {"type": "str", "v": "anon"},
            "persistence": {"type": "saveable"}
          }
        ],
        "components": {
          "c_card": {
            "id": "c_card",
            "name": "Card",
            "params": [
              {"name": "title", "type": {"type": "str"}}
            ],
            "root": "n_card_root",
            "slots": [
              {"name": "content"}
            ]
          }
        },
        "dataModels": {
          "d_account": {
            "fields": [
              {"name": "id", "type": {"type": "str"}},
              {"name": "age", "type": {"type": "nullable", "inner": {"type": "i32"}}}
            ],
            "id": "d_account",
            "name": "Account"
          },
          "d_empty": {"id": "d_empty", "name": "Empty"}
        },
        "enums": {
          "Role": {
            "entries": [{"name": "Admin"}, {"name": "Guest"}],
            "id": "Role",
            "name": "Role"
          }
        },
        "hostFunctions": [
          {
            "name": "fetchAccount",
            "params": [{"name": "accountId", "type": {"type": "str"}}],
            "returns": {"type": "object", "id": "d_account"}
          },
          {
            "name": "logEvent",
            "params": [{"name": "message", "type": {"type": "str"}}],
            "suspend": true
          }
        ],
        "meta": {"name": "HandWritten"},
        "nodes": {
          "n_action": {
            "events": {
              "onClick": {
                "steps": [
                  {
                    "action": "state.set",
                    "args": {
                      "target": {
                        "type": "expr",
                        "expr": {"type": "ref", "target": {"type": "state", "id": "s_label"}}
                      },
                      "value": {"type": "const", "value": {"type": "str", "v": "Tapped"}}
                    }
                  }
                ]
              }
            },
            "id": "n_action",
            "slots": {"content": ["n_action_label"]},
            "type": "m3.Button"
          },
          "n_action_label": {
            "id": "n_action_label",
            "props": {"text": {"type": "const", "value": {"type": "str", "v": "Tap"}}},
            "type": "m3.Text"
          },
          "n_card_body": {
            "id": "n_card_body",
            "props": {"text": {"type": "const", "value": {"type": "str", "v": "Body"}}},
            "type": "m3.Text"
          },
          "n_card_root": {
            "id": "n_card_root",
            "props": {
              "title": {
                "type": "expr",
                "expr": {"type": "ref", "target": {"type": "param", "name": "title"}}
              }
            },
            "slots": {"children": ["n_card_body"]},
            "type": "core.Column"
          },
          "n_greeting": {
            "id": "n_greeting",
            "name": "Greeting",
            "props": {"text": {"type": "const", "value": {"type": "str", "v": "Hello"}}},
            "type": "m3.Text"
          },
          "n_home_root": {
            "id": "n_home_root",
            "modifiers": [
              {"args": {"all": {"type": "const", "value": {"type": "dp", "v": 16}}}, "type": "layout.padding"}
            ],
            "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
            "slots": {"children": ["n_greeting", "n_live", "n_action"]},
            "type": "core.Column"
          },
          "n_live": {
            "id": "n_live",
            "props": {
              "text": {"type": "expr", "expr": {"type": "ref", "target": {"type": "state", "id": "s_label"}}}
            },
            "type": "m3.Text"
          },
          "n_settings_root": {
            "id": "n_settings_root",
            "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 12}}},
            "slots": {"children": ["n_settings_title"]},
            "type": "core.Column"
          },
          "n_settings_title": {
            "id": "n_settings_title",
            "props": {"text": {"type": "const", "value": {"type": "str", "v": "Settings"}}},
            "type": "m3.Text"
          }
        },
        "pages": {
          "p_home": {
            "id": "p_home",
            "name": "Home",
            "root": "n_home_root",
            "route": "/home",
            "state": [
              {
                "id": "s_label",
                "name": "label",
                "type": {"type": "str"},
                "initial": {"type": "str", "v": "Live"}
              }
            ]
          },
          "p_settings": {
            "id": "p_settings",
            "name": "Settings",
            "root": "n_settings_root",
            "route": "/settings",
            "state": [
              {
                "id": "s_enabled",
                "name": "enabled",
                "type": {"type": "bool"},
                "initial": {"type": "bool", "v": true}
              }
            ]
          }
        },
        "resources": {
          "r_greeting": {
            "id": "r_greeting",
            "kind": "string",
            "name": "Greeting",
            "variants": [
              {
                "qualifiers": [{"type": "locale", "tag": "en"}],
                "source": {"type": "text", "value": "Hello"}
              },
              {
                "qualifiers": [],
                "source": {"type": "text", "value": "Hola"}
              }
            ]
          }
        },
        "theme": "t_brand",
        "themes": {
          "t_brand": {
            "colors": {
              "primary": {"dark": "#FFBB86FC", "light": "#FF6200EE"}
            },
            "custom": {
              "brand.accent": {"type": "color", "argb": "#FFFFBB33"}
            },
            "dimensions": {
              "md.spacing.medium": {"v": 16}
            },
            "id": "t_brand",
            "name": "Brand",
            "shapes": {
              "small": {"radius": {"type": "dp", "v": 4}}
            },
            "typography": {
              "body": {"fontSize": {"type": "sp", "v": 14}}
            }
          }
        }
      }
    }
    """.trimIndent()
