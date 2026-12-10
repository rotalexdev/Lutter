package dev.rotalex.lutter.model.dsl

import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.UnaryOp
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.value.Value

/**
 * The expression half of the document DSL (Phase 29): builders over `Expr` so a
 * declaration reads as the expression it is, instead of nested constructor calls.
 *
 * D42's rule still holds — DSL for declarations, builder for protocols — and an
 * expression is a declaration: it is data the document carries, built once and
 * read by every pass. These functions construct exactly the sealed variants they
 * name and nothing else; there is no precedence machinery of its own (Kotlin's
 * operator precedence applies, because infix functions are ordinary calls), and
 * no validation: the model holds shapes, analysis holds rules (§10.4's types are
 * analysis's to check, here as everywhere).
 *
 * Every builder here is a spelling of a constructor that already exists on
 * `Expr`, so a document built through this DSL is byte-identical to one built
 * by hand — which `DslEqualsJsonTest` pins per shape.
 */

/** A literal expression: `constOf("hi")`, `constOf(3)`. */
public fun constOf(value: Value): Expr = Expr.Const(value)

/** A literal string expression. */
public fun constOf(value: String): Expr = Expr.Const(Value.Str(value))

/** A literal boolean expression. */
public fun constOf(value: Boolean): Expr = Expr.Const(Value.Bool(value))

/** A literal 32-bit integer expression. */
public fun constOf(value: Int): Expr = Expr.Const(Value.Int32(value))

/** A read of the state declaration [id]. */
public fun stateOf(id: StateId): Expr = Expr.Ref(RefTarget.State(id))

/** A read of the state declaration named [id]. */
public fun stateOf(id: String): Expr = stateOf(StateId(id))

/** A read of a page/component parameter named [name]. */
public fun paramOf(name: ParamName): Expr = Expr.Ref(RefTarget.Param(name))

/** A read of the parameter named [name]. */
public fun paramOf(name: String): Expr = paramOf(ParamName(name))

/** A read of an event argument, by name. Legal only inside a handler expression. */
public fun eventArg(name: String): Expr = Expr.Ref(RefTarget.EventArg(name))

/** A read of an iteration variable, by name. */
public fun itemOf(name: String): Expr = Expr.Ref(RefTarget.Item(name))

/** A field read: `user.name()` builds `Member(user, "name")`. */
public fun Expr.member(name: String, safe: Boolean = false): Expr = Expr.Member(this, name, safe)

/** A safe field read: `user?.name()` builds `Member(user, "name", safe = true)`. */
public fun Expr.memberSafe(name: String): Expr = Expr.Member(this, name, safe = true)

/** A call into the function registry: `callOf("str.trim", text)`. */
public fun callOf(function: FunctionId, vararg args: Expr): Expr = Expr.Call(function, args.toList())

/** A call into the function registry, naming the function as a string. */
public fun callOf(function: String, vararg args: Expr): Expr = callOf(FunctionId(function), *args)

/** Logical negation: `!ready`. */
public operator fun Expr.not(): Expr = Expr.Unary(UnaryOp.Not, this)

/** Arithmetic negation: `-amount`. */
public operator fun Expr.unaryMinus(): Expr = Expr.Unary(UnaryOp.Neg, this)

/** `a + b`. */
public infix fun Expr.plus(other: Expr): Expr = Expr.Binary(BinaryOp.Add, this, other)

/** `a - b`. */
public infix fun Expr.minus(other: Expr): Expr = Expr.Binary(BinaryOp.Sub, this, other)

/** `a * b`. */
public infix fun Expr.times(other: Expr): Expr = Expr.Binary(BinaryOp.Mul, this, other)

/** `a == b`. */
public infix fun Expr.eq(other: Expr): Expr = Expr.Binary(BinaryOp.Eq, this, other)

/** `a != b`. */
public infix fun Expr.neq(other: Expr): Expr = Expr.Binary(BinaryOp.Neq, this, other)

/** `a < b`. */
public infix fun Expr.lt(other: Expr): Expr = Expr.Binary(BinaryOp.Lt, this, other)

/** `a <= b`. */
public infix fun Expr.le(other: Expr): Expr = Expr.Binary(BinaryOp.Le, this, other)

/** `a > b`. */
public infix fun Expr.gt(other: Expr): Expr = Expr.Binary(BinaryOp.Gt, this, other)

/** `a >= b`. */
public infix fun Expr.ge(other: Expr): Expr = Expr.Binary(BinaryOp.Ge, this, other)

/** `a && b` (short-circuiting in both backends). */
public infix fun Expr.and(other: Expr): Expr = Expr.Binary(BinaryOp.And, this, other)

/** `a || b` (short-circuiting in both backends). */
public infix fun Expr.or(other: Expr): Expr = Expr.Binary(BinaryOp.Or, this, other)

/** A conditional: `iff(count gt constOf(0), yes, no)`. Both branches are mandatory (§10.2). */
public fun iff(cond: Expr, then: Expr, otherwise: Expr): Expr = Expr.If(cond, then, otherwise)

/** A list literal: `listOfExpr(a, b)`. */
public fun listOfExpr(vararg items: Expr): Expr = Expr.ListLiteral(items.toList())

/**
 * String interpolation over parts: `template("Hello, ", user.member("name"))`.
 *
 * Parts may be string literals or any expression; analysis checks their types
 * (§10.4), the same as every other shape here.
 */
public fun template(vararg parts: Expr): Expr = Expr.Template(parts.toList())
