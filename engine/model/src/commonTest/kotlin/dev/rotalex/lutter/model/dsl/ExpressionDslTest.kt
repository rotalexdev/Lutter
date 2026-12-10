package dev.rotalex.lutter.model.dsl

import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.UnaryOp
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Phase 29 DSL slice: every builder is a spelling of the constructor it names, so a
 * document built through the DSL is the document built by hand — the same claim
 * `DslEqualsJsonTest` makes for declarations, pinned here per expression shape.
 */
class ExpressionDslTest {

    @Test
    fun `literals and reads spell their constructors`() {
        assertEquals(Expr.Const(Value.Str("hi")), constOf("hi"))
        assertEquals(Expr.Const(Value.Int32(3)), constOf(3))
        assertEquals(Expr.Const(Value.Bool(true)), constOf(true))
        assertEquals(Expr.Ref(RefTarget.State(StateId("s_count"))), stateOf("s_count"))
        assertEquals(Expr.Ref(RefTarget.Param(ParamName("title"))), paramOf("title"))
        assertEquals(Expr.Ref(RefTarget.EventArg("text")), eventArg("text"))
        assertEquals(Expr.Ref(RefTarget.Item("item")), itemOf("item"))
    }

    @Test
    fun `infix operators build the binary variant in order`() {
        val count = stateOf("s_count")
        assertEquals(Expr.Binary(BinaryOp.Add, count, constOf(1)), count plus constOf(1))
        assertEquals(Expr.Binary(BinaryOp.Sub, count, constOf(1)), count minus constOf(1))
        assertEquals(Expr.Binary(BinaryOp.Mul, count, constOf(2)), count times constOf(2))
        assertEquals(Expr.Binary(BinaryOp.Eq, count, constOf(0)), count eq constOf(0))
        assertEquals(Expr.Binary(BinaryOp.Neq, count, constOf(0)), count neq constOf(0))
        assertEquals(Expr.Binary(BinaryOp.Lt, count, constOf(9)), count lt constOf(9))
        assertEquals(Expr.Binary(BinaryOp.Le, count, constOf(9)), count le constOf(9))
        assertEquals(Expr.Binary(BinaryOp.Gt, count, constOf(0)), count gt constOf(0))
        assertEquals(Expr.Binary(BinaryOp.Ge, count, constOf(0)), count ge constOf(0))
    }

    @Test
    fun `logic, negation and access spell their variants`() {
        val ready = stateOf("s_ready")
        assertEquals(Expr.Unary(UnaryOp.Not, ready), !ready)
        assertEquals(Expr.Unary(UnaryOp.Neg, stateOf("s_amount")), -stateOf("s_amount"))
        assertEquals(
            Expr.Binary(BinaryOp.And, ready, constOf(true)),
            ready and constOf(true),
        )
        assertEquals(
            Expr.Binary(BinaryOp.Or, ready, constOf(false)),
            ready or constOf(false),
        )
        val user = stateOf("s_user")
        assertEquals(Expr.Member(user, "name"), user.member("name"))
        assertEquals(Expr.Member(user, "name", safe = true), user.memberSafe("name"))
    }

    @Test
    fun `calls, conditionals, lists and templates spell their variants`() {
        val text = stateOf("s_text")
        assertEquals(
            Expr.Call(FunctionId("str.trim"), listOf(text)),
            callOf("str.trim", text),
        )
        assertEquals(
            Expr.If(constOf(true), constOf("yes"), constOf("no")),
            iff(constOf(true), constOf("yes"), constOf("no")),
        )
        assertEquals(
            Expr.ListLiteral(listOf(constOf(1), constOf(2))),
            listOfExpr(constOf(1), constOf(2)),
        )
        assertEquals(
            Expr.Template(listOf(constOf("Hello, "), stateOf("s_name"))),
            template(constOf("Hello, "), stateOf("s_name")),
        )
    }
}
