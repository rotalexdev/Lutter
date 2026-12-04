package dev.rotalex.lutter.editor

import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.codegen.CodegenOptions
import dev.rotalex.lutter.codegen.GeneratedFiles
import dev.rotalex.lutter.codegen.KotlinGenerator
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Phase 18.7's acceptance (S4, S5): a handler built through the step commands generates the same
 * Kotlin as the same handler written as a sequence.
 *
 * ### What "built through the commands" means
 *
 * The three edits are exactly the ones the pane dispatches, in the order a person makes them:
 * write the step that will live inside the arm, wrap it into the arm (a branch the document does
 * not have has no rows to insert into, so the arm is made by wrapping), then type the condition.
 * The test drives [EditorSession] rather than a document it assembled, because §25.1's rule is
 * that the editor asks the controller for a document and never builds one — a test that built the
 * sequence itself would prove nothing about the pane.
 *
 * ### Why the comparison is generation and not the document
 *
 * "The graph produces what a hand-written sequence would" is a claim about output. Two documents
 * can differ in a field nobody reads and still render the same; the generated files are what the
 * user ships, so equality there is the strongest statement this seam can make. The host tests
 * (`EditorScreenTest`, `AndroidEditorScreenTest`) prove the same handler is reachable by clicking;
 * this one proves the clicks land on the sequence a person would have typed.
 *
 * ### Why the builtin schema
 *
 * Generation is a per-component binding, and the module's synthetic fixture schema deliberately
 * carries none. The builtins are what a shipped app is generated from, which is the only schema
 * this claim is interesting for.
 */
class HandlerAcceptanceTest {

    private val schema = BuiltinEngine.schema()
    private val button: NodeId = NodeId("n_go")
    private val press: EventKey = EventKey("onClick")

    @Test
    fun `a handler authored through the step commands generates the written sequence`() {
        val authored = authorConditional()
        val written = document(writtenConditional())

        val authoredFiles: GeneratedFiles = generate(authored)
        val writtenFiles: GeneratedFiles = generate(written)

        assertTrue(authoredFiles.files.isNotEmpty(), "generation produced nothing, so nothing was compared")
        assertEquals(writtenFiles, authoredFiles, "the authored handler is not the written one")

        // The conditional reached the screen rather than only the document: a generator that
        // dropped an arm would still produce files, and the equality above would compare two
        // equally empty handlers.
        val source: String = authoredFiles.files.joinToString("\n") { it.content }
        assertContains(source, "if (true)")
        assertContains(source, "navigator.back()")
    }

    @Test
    fun `the authored handler is the one the analysis accepts`() {
        val authored = authorConditional()

        val result = Analyzer(schema).analyze(authored)

        assertFalse(result.hasErrors, "the authored handler must resolve: ${result.diagnostics}")
        val step = authored.nodes.getValue(button).events.getValue(press).steps.single()
        assertEquals(ActionId("flow.if"), step.action)
        assertEquals(PropertyValue.Const(Value.Bool(true)), step.args.getValue(COND))
        assertEquals(
            listOf("nav.back"),
            step.branches.getValue(BranchName("then")).steps.map { it.action.value },
        )
        assertEquals(setOf(BranchName("then")), step.branches.keys, "the wrap must not invent the else arm")
    }

    /** The handler as a person builds it in the pane: one step, wrapped, then its condition typed. */
    private fun authorConditional(): UiDocument {
        val session = EditorSession.open(document(null), schema)

        assertIs<CommandResult.Ok>(
            session.dispatch(
                Command.InsertStep(
                    node = button,
                    event = press,
                    into = emptyList(),
                    index = 0,
                    step = ActionStep(ActionId("nav.back")),
                ),
            ),
            "the pane's first click must insert the step",
        )
        assertIs<CommandResult.Ok>(
            session.dispatch(
                Command.WrapInBranch(
                    node = button,
                    event = press,
                    from = listOf("step0"),
                    count = 1,
                    action = ActionId("flow.if"),
                    branch = BranchName("then"),
                ),
            ),
            "the pane's wrap must put the step in the then arm",
        )
        assertIs<PropertyWrite.Applied>(
            session.setStepArg(button, press, listOf("step0"), COND, "true"),
            "the condition field must accept the literal",
        )
        return session.document
    }

    private fun generate(document: UiDocument): GeneratedFiles {
        val resolved = assertNotNull(
            Analyzer(schema).analyze(document).resolved,
            "the fixture must analyze before it can be generated",
        )
        return KotlinGenerator(schema, CodegenOptions(PACKAGE)).generate(resolved).files
    }

    /** The handler as a person would type it: one `if` with a `then` arm and no `else`. */
    private fun writtenConditional(): ActionSequence = sequence {
        step("flow.if", args = mapOf(COND to PropertyValue.Const(Value.Bool(true)))) {
            branch("then") { step("nav.back") }
        }
    }

    /** One page whose root is a column holding a button whose handler is [handler], if any. */
    private fun document(handler: ActionSequence?): UiDocument = buildDocument("Handler") {
        page(name = "Home", route = "home", id = PageId("p_home")) {
            node("core.Column", id = NodeId("n_root")) {
                val buttonNode = node("m3.Button", id = button) {
                    if (handler != null) event(press, handler)
                    val label = node("m3.Text", id = NodeId("n_label")) {
                        prop("text", Value.Str("Go"))
                    }
                    slot("content", listOf(label))
                }
                slot("children", listOf(buttonNode))
            }
        }
    }

    private companion object {
        const val PACKAGE: String = "com.example.handler"
    }
}
