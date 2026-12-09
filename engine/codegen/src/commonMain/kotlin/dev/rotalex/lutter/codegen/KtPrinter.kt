package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.function.FunctionPrecedence

/**
 * IR to text: 4-space indent, LF, one blank line between declarations, trailing newline.
 *
 * Imports compute from the symbols the tree actually uses; conflicts alias deterministically
 * while declared names always win, and aliased usages render with their alias. Same input
 * prints byte-identical output every run.
 */
public class KtPrinter(
    private val policy: ImportPolicy = ImportPolicy(),
    private val formatting: FormattingOptions = FormattingOptions(),
) {
    /** Full source text of [file], ending in exactly one newline. */
    public fun print(file: KtFile): String = printTraced(file).first

    /**
     * [file]'s text and the range each traced call occupies in it.
     *
     * One renderer, not two: the markers a traced call wraps itself in are stripped here, so the
     * text this returns is byte-identical to [print]'s and a golden that pins one pins both.
     */
    internal fun printTraced(file: KtFile): Pair<String, List<EmitSpan>> = extractSpans(render(file))

    private fun render(file: KtFile): String = buildString {
        if (file.header != null) appendLine(file.header)
        appendLine("package " + file.pkg)
        appendLine()
        val imports: ImportBlock = renderImports(file)
        if (imports.lines.isNotEmpty()) {
            for (line in imports.lines) appendLine(line)
            appendLine()
        }
        for ((index, declaration) in file.declarations.withIndex()) {
            if (index > 0) appendLine()
            append(renderDeclaration(declaration, 0, imports.aliases))
            appendLine()
        }
    }

    // Declared names win: any import sharing one aliases, so generated code still compiles.
    private fun renderImports(file: KtFile): ImportBlock {
        val declared: Set<String> = file.declarations.mapNotNull { declaredNameOf(it) }.toSet()
        val seen: MutableMap<String, MutableList<KotlinSymbol>> = LinkedHashMap()
        collectSymbols(file, seen)
        val plain: MutableList<String> = mutableListOf()
        val aliased: MutableList<String> = mutableListOf()
        val taken: MutableSet<String> = declared.toMutableSet()
        val aliases: MutableMap<String, String> = mutableMapOf()
        val names: List<String> = seen.keys.sorted()
        for (name in names) {
            val symbols: List<KotlinSymbol> = seen.getValue(name).distinct().sortedBy { it.fqn() }
            if (symbols.size == 1 && name !in declared) {
                plain += "import " + symbols.single().fqn()
                taken += name
            } else if (name !in declared) {
                plain += "import " + symbols.first().fqn()
                taken += name
                for (symbol in symbols.drop(1)) {
                    val alias: String = aliasOf(symbol, taken)
                    aliases[symbol.fqn()] = alias
                    aliased += "import " + symbol.fqn() + " as " + alias
                }
            } else {
                for (symbol in symbols) {
                    val alias: String = aliasOf(symbol, taken)
                    aliases[symbol.fqn()] = alias
                    aliased += "import " + symbol.fqn() + " as " + alias
                }
            }
        }
        return ImportBlock(plain.sorted() + aliased.sorted(), aliases)
    }

    /**
     * The name this declaration introduces at file scope.
     *
     * File scope only: a class member cannot shadow a top-level import, so naming it a
     * declared name would alias an import nothing collides with.
     */
    private fun declaredNameOf(declaration: KtDeclaration): String? = when (declaration) {
        is KtDeclaration.Function -> declaration.name
        is KtDeclaration.Property -> declaration.name
        is KtDeclaration.Class -> declaration.name
        is KtDeclaration.Interface -> declaration.name
        is KtDeclaration.Object -> declaration.name
        is KtDeclaration.Enum -> declaration.name
    }

    // Alias from the owning package's last segment: `material.Text` becomes `MaterialText`.
    private fun aliasOf(symbol: KotlinSymbol, taken: MutableSet<String>): String {
        val stem: String = symbol.packageName.substringAfterLast('.')
            .replaceFirstChar { it.uppercaseChar() } + symbol.name
        var alias: String = stem
        var suffix: Int = 2
        while (alias in taken) {
            alias = stem + suffix.toString()
            suffix += 1
        }
        taken += alias
        return alias
    }

    private fun renderDeclaration(
        declaration: KtDeclaration,
        indent: Int,
        aliases: Map<String, String>,
        abstractMember: Boolean = false,
    ): String = when (declaration) {
        is KtDeclaration.Function -> renderFunction(declaration, indent, aliases, abstractMember)
        is KtDeclaration.Property -> renderProperty(declaration, indent, aliases)
        is KtDeclaration.Class -> renderClass(declaration, indent, aliases)
        is KtDeclaration.Interface -> renderInterface(declaration, indent, aliases)
        is KtDeclaration.Object -> renderObject(declaration, indent, aliases)
        is KtDeclaration.Enum -> renderEnum(declaration, indent, aliases)
    }

    /** One `@` line per annotation, sorted by name so two runs over one tree agree. */
    private fun renderAnnotations(
        annotations: List<KtAnnotation>,
        indent: Int,
        aliases: Map<String, String>,
    ): String = annotations.sortedBy { it.symbol.name }.joinToString("") { annotation ->
        val name: String = aliases[annotation.symbol.fqn()] ?: annotation.symbol.name
        val args: String = annotation.args.joinToString(", ") { renderExpr(it, indent, aliases) }
        indentOf(indent) + "@" + name + (if (annotation.args.isEmpty()) "" else "(" + args + ")") + "\n"
    }

    // Explicit `public`: the generated module builds with explicitApi, and the IR carries no
    // visibility to write. The property and class branches print it for the same reason.
    private fun renderFunction(
        function: KtDeclaration.Function,
        indent: Int,
        aliases: Map<String, String>,
        abstractMember: Boolean = false,
    ): String = buildString {
        // The opt-in first, the way Kotlin convention writes it: the `::class` form keeps the
        // requirement local to this function, which a bare marker annotation would not.
        if (function.optIns.isNotEmpty()) {
            val markers: String = function.optIns
                .sortedWith(compareBy({ it.packageName }, { it.name }))
                .joinToString(", ") { (aliases[it.fqn()] ?: it.name) + "::class" }
            append(indentOf(indent) + "@OptIn(" + markers + ")\n")
        }
        append(renderAnnotations(function.annotations, indent, aliases))
        append(indentOf(indent) + "public ")
        if (function.suspending) append("suspend ")
        append("fun " + function.name + "(")
        append(function.params.joinToString(", ") { renderParam(it, aliases) })
        append(")")
        val returned: String = function.type?.let { ": " + renderExpr(it, indent, aliases) } ?: ""
        append(returned)
        if (function.body.isEmpty()) {
            // An interface member with no body is abstract, and `fun f(): String {}` is not
            // Kotlin: braces would declare a body the tree does not hold and the missing
            // return then fails at compile. Elsewhere the same tree is an empty fallback,
            // which `{}` spells.
            if (!abstractMember) append(" {}")
        } else {
            append(" {")
            append("\n")
            for (stmt in function.body) append(renderStmt(stmt, indent + 1, aliases) + "\n")
            append(indentOf(indent) + "}")
        }
    }

    /**
     * `val`/`var`, an optional type, then `=`, `by` or `get()` — at file scope, as a class member,
     * or in a primary constructor.
     *
     * The three sources of a value are separate fields because Kotlin spells them differently
     * and accepts only one: a node carrying an initializer and a delegate is refused.
     *
     * `public` is written even in a constructor, where §16.6's example omits it: the generated
     * module builds with explicitApi, and a primary-constructor property without a visibility is
     * a compile error there. An explicit [KtDeclaration.Property.visibility] replaces it —
     * `private val backStack` is the one this module emits.
     */
    private fun renderProperty(
        property: KtDeclaration.Property,
        indent: Int,
        aliases: Map<String, String>,
    ): String {
        if (property.initializer != null && property.delegate != null) {
            throw CodegenBug(
                "Property '" + property.name + "' has an initializer and a delegate; Kotlin allows one",
            )
        }
        val keyword: String =
            (property.visibility ?: "public") + " " + if (property.mutable) "var " else "val "
        val declared: String = property.type?.let { ": " + renderExpr(it, indent, aliases) } ?: ""
        val assigned: String = property.initializer?.let { " = " + renderExpr(it, indent, aliases) }
            ?: property.delegate?.let { " by " + renderExpr(it, indent, aliases) }
            ?: ""
        val getter: String = property.getter?.let {
            "\n" + indentOf(indent + 1) + "get() = " + renderExpr(it, indent + 1, aliases)
        } ?: ""
        val setter: String = property.setter?.let { body ->
            val head: String = "\n" + indentOf(indent + 1) + "set(value) {\n"
            head + body.joinToString("") { renderStmt(it, indent + 2, aliases) + "\n" } +
                indentOf(indent + 1) + "}"
        } ?: ""
        return renderAnnotations(property.annotations, indent, aliases) +
            indentOf(indent) + keyword + property.name + declared + assigned + getter + setter
    }

    /** Braces on the head line when empty, one blank line between members otherwise. */
    private fun renderClass(
        clazz: KtDeclaration.Class,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        append(renderAnnotations(clazz.annotations, indent, aliases))
        append(indentOf(indent) + "public " + (if (clazz.data) "data " else "") + "class " + clazz.name)
        val annotation: KotlinSymbol? = clazz.constructorAnnotation
        if (annotation != null) {
            append(" @" + refOf(KtSymbolRef(annotation), aliases) + " constructor")
        }
        append(renderConstructor(clazz, indent, aliases))
        // The supertype follows the constructor, which is Kotlin's own order:
        // `class X(private val y: Int) : Base()`. Its own parentheses are empty because the
        // platform types a holder extends all have a no-argument constructor.
        clazz.supertype?.let { append(" : " + refOf(KtSymbolRef(it), aliases) + "()") }
        // A data class with no members closes on its constructor: `data class User(val name: String)`
        // is the whole declaration, and the braces §16.6's example omits would be noise.
        if (!(clazz.data && clazz.members.isEmpty())) {
            appendMembers(clazz.members, indent, aliases, this)
        }
    }

    /**
     * `public enum class Role { Admin, User }` — one entry per line with a trailing comma, the
     * shape §16.3 writes for a declaration list.
     *
     * An entry is a name and nothing else: §16.6 gives a document enum's entry its own name as
     * the symbol, so there is no constructor call to render.
     */
    private fun renderEnum(
        declaration: KtDeclaration.Enum,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        append(renderAnnotations(declaration.annotations, indent, aliases))
        append(indentOf(indent) + "public enum class " + declaration.name)
        if (declaration.entries.isEmpty()) {
            append(" {}")
        } else {
            append(" {\n")
            for (entry in declaration.entries) append(indentOf(indent + 1) + entry + ",\n")
            append(indentOf(indent) + "}")
        }
    }

    /**
     * `sealed interface Route`, spelled the same way a class is apart from the keyword, and it
     * hands its members down marked abstract: a member whose body is empty is a declaration,
     * not a definition, so it prints without braces.
     */
    private fun renderInterface(
        declaration: KtDeclaration.Interface,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        append(renderAnnotations(declaration.annotations, indent, aliases))
        append(indentOf(indent) + "public ")
        if (declaration.sealed) append("sealed ")
        append("interface " + declaration.name)
        if (declaration.supertypes.isNotEmpty()) {
            append(" : " + declaration.supertypes.joinToString(", ") { renderExpr(it, indent, aliases) })
        }
        appendMembers(declaration.members, indent, aliases, this, abstractMembers = true)
    }

    /** `data object Home : Route`: the keyword, the name, and the supertypes it closes over. */
    private fun renderObject(
        declaration: KtDeclaration.Object,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        append(renderAnnotations(declaration.annotations, indent, aliases))
        append(indentOf(indent) + "public ")
        if (declaration.data) append("data ")
        append("object " + declaration.name)
        if (declaration.supertypes.isNotEmpty()) {
            append(" : " + declaration.supertypes.joinToString(", ") { renderExpr(it, indent, aliases) })
        }
        // A marker keeps the bare header: `data object Home` needs no braces, and the routes a
        // strategy declares without a body are the majority of them.
        if (declaration.members.isNotEmpty()) appendMembers(declaration.members, indent, aliases, this)
    }

    private fun appendMembers(
        members: List<KtDeclaration>,
        indent: Int,
        aliases: Map<String, String>,
        into: StringBuilder,
        abstractMembers: Boolean = false,
    ): Unit {
        if (members.isEmpty()) {
            into.append(" {}")
            return
        }
        into.append(" {\n")
        for ((index, member) in members.withIndex()) {
            if (index > 0) into.append("\n")
            into.append(renderDeclaration(member, indent + 1, aliases, abstractMembers) + "\n")
        }
        into.append(indentOf(indent) + "}")
    }

    /**
     * `(private val backStack: MutableList<Route> = …)` in the head, not the body.
     *
     * Refuses what a head has nowhere to put: an annotation line and a getter both need a line
     * of their own, and a constructor has no line of its own to give them.
     */
    private fun renderConstructor(
        clazz: KtDeclaration.Class,
        indent: Int,
        aliases: Map<String, String>,
    ): String {
        if (clazz.constructorProperties.isEmpty()) {
            // `@Inject constructor()`: a constructor annotation has to be attached to a
            // constructor, so the parentheses exist even when nothing is passed.
            return if (clazz.constructorAnnotation != null) "()" else ""
        }
        for (property in clazz.constructorProperties) {
            if (property.annotations.isNotEmpty() || property.getter != null) {
                throw CodegenBug(
                    "Constructor property '" + property.name +
                        "' carries an annotation or a getter, and a constructor head has neither",
                )
            }
        }
        return "(" + clazz.constructorProperties.joinToString(", ") { renderProperty(it, indent, aliases) } + ")"
    }

    private fun renderParam(param: KtParam, aliases: Map<String, String>): String {
        val declared: String = param.name + ": " + renderExpr(param.type, 0, aliases)
        val default: KtExpr? = param.default
        if (default == null) return declared
        return declared + " = " + renderExpr(default, 0, aliases)
    }

    private fun renderStmt(stmt: KtStmt, indent: Int, aliases: Map<String, String>): String =
        when (stmt) {
            is KtStmt.Expr -> indentOf(indent) + renderExpr(stmt.expr, indent, aliases)
            is KtStmt.LocalProperty -> indentOf(indent) + renderLocalProperty(stmt, indent, aliases)
            is KtStmt.Assign -> indentOf(indent) + renderExpr(stmt.target, indent, aliases) +
                " = " + renderExpr(stmt.value, indent, aliases)
            is KtStmt.When -> indentOf(indent) + renderWhen(stmt, indent, aliases)
            is KtStmt.If -> indentOf(indent) + renderIf(stmt, indent, aliases)
            is KtStmt.Try -> indentOf(indent) + renderTry(stmt, indent, aliases)
            is KtStmt.Return -> indentOf(indent) +
                (stmt.value?.let { "return " + renderExpr(it, indent, aliases) } ?: "return")
        }

    // `when (subject) {` on the head, one arm per line, every arm braced: an arm holds a screen
    // call that expands over lines, and a bare `Route.Home -> HomeScreen(` reads as one
    // continued statement rather than an arm.
    private fun renderWhen(stmt: KtStmt.When, indent: Int, aliases: Map<String, String>): String = buildString {
        append("when (" + renderExpr(stmt.subject, indent, aliases) + ") {\n")
        for (branch in stmt.branches) {
            append(indentOf(indent + 1) + renderExpr(branch.value, indent + 1, aliases) + " -> {\n")
            for (inner in branch.body) append(renderStmt(inner, indent + 2, aliases) + "\n")
            append(indentOf(indent + 1) + "}\n")
        }
        val otherwise: List<KtStmt>? = stmt.otherwise
        if (otherwise != null) {
            append(indentOf(indent + 1) + "else -> {\n")
            for (inner in otherwise) append(renderStmt(inner, indent + 2, aliases) + "\n")
            append(indentOf(indent + 1) + "}\n")
        }
        append(indentOf(indent) + "}")
    }

    // The statement shape's missing else is legal in statement position: a guarded call that
    // renders nothing is the same silence the runtime's `if` renders.
    private fun renderIf(stmt: KtStmt.If, indent: Int, aliases: Map<String, String>): String = buildString {
        append("if (" + renderExpr(stmt.cond, indent, aliases) + ") {\n")
        for (inner in stmt.then) append(renderStmt(inner, indent + 1, aliases) + "\n")
        append(indentOf(indent) + "}")
    }

    private fun renderTry(stmt: KtStmt.Try, indent: Int, aliases: Map<String, String>): String = buildString {
        append("try {\n")
        for (inner in stmt.body) append(renderStmt(inner, indent + 1, aliases) + "\n")
        append(indentOf(indent) + "}")
        for (arm in stmt.catches) {
            append(" catch (" + arm.name + ": " + renderExpr(arm.type, indent, aliases) + ") {\n")
            for (inner in arm.body) append(renderStmt(inner, indent + 1, aliases) + "\n")
            append(indentOf(indent) + "}")
        }
    }

    // No `public` here: a local is not a declaration, and explicitApi governs declarations.
    private fun renderLocalProperty(
        stmt: KtStmt.LocalProperty,
        indent: Int,
        aliases: Map<String, String>,
    ): String {
        if (stmt.initializer != null && stmt.delegate != null) {
            throw CodegenBug(
                "Local '" + stmt.name + "' has an initializer and a delegate; Kotlin allows one",
            )
        }
        val keyword: String = if (stmt.mutable) "var " else "val "
        val declared: String = stmt.type?.let { ": " + renderExpr(it, indent, aliases) } ?: ""
        val assigned: String = stmt.initializer?.let { " = " + renderExpr(it, indent, aliases) }
            ?: stmt.delegate?.let { " by " + renderExpr(it, indent, aliases) }
            ?: ""
        return keyword + stmt.name + declared + assigned
    }

    // First line unindented (the caller positions it); continuations carry absolute indent.
    private fun renderExpr(expr: KtExpr, indent: Int, aliases: Map<String, String>): String =
        when (expr) {
            is KtExpr.Literal -> expr.text
            is KtExpr.Name -> expr.name
            is KtExpr.Snippet -> expr.text
            is KtExpr.StringTemplate -> renderTemplate(expr, indent, aliases)
            is KtExpr.Lambda -> renderLambda(expr, indent, aliases).trimStart()
            is KtExpr.Member -> {
                val access: String = if (expr.safe) "?." else "."
                operand(expr.receiver, indent, aliases, KtBinding.Postfix) + access + expr.name
            }
            is KtExpr.Ref -> refOf(expr.symbol, aliases)
            is KtExpr.Call -> {
                val rendered: String = renderCall(expr, indent, aliases)
                val trace: EmitTrace? = expr.trace
                if (trace == null) rendered else traceMarker(trace) + rendered + TraceEnd
            }
            is KtExpr.PatternCall -> renderPatternCall(expr, indent, aliases)
            is KtExpr.Delegate -> renderExpr(expr.holder, indent, aliases)
            is KtExpr.Chain -> renderChain(expr, indent, aliases)
            // The right operand asks for one level more: every operator here is left-associative,
            // so `a - (b - c)` and `(a - b) - c` are two trees and only one may lose the parens.
            is KtExpr.Binary -> operand(expr.left, indent, aliases, expr.op.precedence) +
                " " + expr.op.symbol + " " +
                operand(expr.right, indent, aliases, expr.op.precedence + 1)
            is KtExpr.Unary -> expr.op.symbol + operand(expr.operand, indent, aliases, KtBinding.Prefix)
            is KtExpr.IfElse -> "if (" + renderExpr(expr.cond, indent, aliases) + ") " +
                renderExpr(expr.then, indent, aliases) + " else " + renderExpr(expr.otherwise, indent, aliases)
            is KtCall -> renderKtCall(expr, indent, aliases)
            // The closing bracket follows the last argument with nothing between: the comma is
            // what separates arguments, so `List<List<Int>>` must not grow a space before `>`.
            is KtExpr.TypeApplication -> renderExpr(expr.base, indent, aliases) + "<" +
                expr.args.joinToString(", ") { renderExpr(it, indent, aliases) } + ">"
            is KtExpr.Nullable -> renderExpr(expr.inner, indent, aliases) + "?"
            is KtExpr.TypeProjection ->
                (if (expr.variance == TypeVariance.In) "in " else "out ") +
                    renderExpr(expr.inner, indent, aliases)
            is KtExpr.FunctionType -> "(" +
                expr.params.joinToString(", ") { renderExpr(it, indent, aliases) } +
                ") -> " + renderExpr(expr.returns, indent, aliases)
        }

    /**
     * [expr] as an operand of something binding at [min], parenthesised when it binds looser.
     *
     * An equal level on the right parenthesises too, for the reason [renderExpr]'s binary branch
     * gives. Every other position — a call argument, an `if` branch — is delimited by its own
     * punctuation and passes [KtBinding.Conditional].
     */
    private fun operand(expr: KtExpr, indent: Int, aliases: Map<String, String>, min: Int): String {
        val rendered: String = renderExpr(expr, indent, aliases)
        if (levelOf(expr) >= min) return rendered
        return "(" + rendered + ")"
    }

    /** What [expr] binds as. Anything unlisted is an atom, which is what Kotlin says it is. */
    private fun levelOf(expr: KtExpr): Int = when (expr) {
        is KtExpr.Binary -> expr.op.precedence
        is KtExpr.Unary -> KtBinding.Prefix
        is KtExpr.IfElse -> KtBinding.Conditional
        is KtExpr.PatternCall -> levelOf(expr.precedence)
        // A delegate prints as its holder, so it binds as the holder does.
        is KtExpr.Delegate -> levelOf(expr.holder)
        else -> KtBinding.Atom
    }

    /**
     * A template's declared level, resolved into the ladder [KtOp] uses.
     *
     * `Comparison` is the equality level, not the ordering one: `core.isNull`'s `{0} == null` is
     * `==`, and a level looser than its own text is how `a == null == b == null` got emitted.
     */
    private fun levelOf(level: FunctionPrecedence): Int = when (level) {
        FunctionPrecedence.Atom -> KtBinding.Atom
        FunctionPrecedence.Call -> KtBinding.Postfix
        FunctionPrecedence.Comparison -> KtBinding.Equality
        FunctionPrecedence.Elvis -> KtBinding.Elvis
    }

    private fun refOf(ref: KtSymbolRef, aliases: Map<String, String>): String {
        val name: String = aliases[ref.symbol.fqn()] ?: ref.symbol.name
        val member: String? = ref.member
        if (member == null) return name
        return name + "." + member
    }

    private fun renderCall(call: KtExpr.Call, indent: Int, aliases: Map<String, String>): String {
        val callee: String = renderExpr(call.callee, indent, aliases)
        val trailing: KtExpr.Lambda? = call.trailing
        if (call.args.isEmpty() && trailing == null) return callee + "()"
        if (call.args.isEmpty()) return callee + renderLambda(checkNotNull(trailing), indent, aliases)
        val single: KtArg = call.args.singleOrNull() ?: return expandedCall(callee, call, indent, aliases)
        if (single.name == null && trailing == null) {
            val value: String = renderExpr(single.value, indent, aliases)
            if (!value.contains('\n') && visibleLength(value) <= formatting.shortArgWidth) {
                return callee + "(" + value + ")"
            }
        }
        return expandedCall(callee, call, indent, aliases)
    }

    /**
     * A template with its `{0}` placeholders filled from [KtExpr.PatternCall.args].
     *
     * An argument binds at postfix level or looser: a `{0}` may be a receiver inside the pattern
     * (`{0}.size`), and the pattern's own text is the only thing that knows which. Parentheses
     * the pattern does not need are the price of not reading its text for a binding level.
     */
    private fun renderPatternCall(
        call: KtExpr.PatternCall,
        indent: Int,
        aliases: Map<String, String>,
    ): String {
        val bound: Set<Int> = Placeholder.findAll(call.pattern)
            .map { it.groupValues[1].toInt() }
            .toSet()
        if (bound != call.args.indices.toSet()) {
            throw CodegenBug(
                "Pattern '" + call.pattern + "' binds arguments " + bound.sorted() +
                    " and the call carries " + call.args.indices.toList(),
            )
        }
        val filled: StringBuilder = StringBuilder()
        var cursor: Int = 0
        for (match in Placeholder.findAll(call.pattern)) {
            filled.append(call.pattern.substring(cursor, match.range.first))
            filled.append(operand(call.args[match.groupValues[1].toInt()], indent, aliases, KtBinding.Postfix))
            cursor = match.range.last + 1
        }
        filled.append(call.pattern.substring(cursor))
        return filled.toString()
    }

    // `${...}` for every part, and a part that spans lines is refused rather than emitted: a
    // string literal cannot hold one, and §16.3 forbids reflowing a literal to make room.
    private fun renderTemplate(
        template: KtExpr.StringTemplate,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        append('"')
        for (part in template.parts) {
            when (part) {
                is KtTemplatePart.Text -> append(part.text)
                is KtTemplatePart.Interpolation -> {
                    val inner: String = renderExpr(part.expr, indent, aliases)
                    if (inner.contains('\n')) {
                        throw CodegenBug("A string template cannot hold an expression over lines: " + inner)
                    }
                    append("\${" + inner + "}")
                }
            }
        }
        append('"')
    }

    private fun expandedCall(
        callee: String,
        call: KtExpr.Call,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        append(callee + "(")
        if (call.args.isEmpty()) {
            append(")")
        } else {
            append("\n")
            for (arg in call.args) {
                // Nested values render at the arg's own indent; only the first line is
                // positioned here, continuations already carry absolute indent.
                val head: String = if (arg.name == null) "" else arg.name + " = "
                val lines: List<String> = (head + renderExpr(arg.value, indent + 1, aliases)).split('\n')
                val out: MutableList<String> = mutableListOf(indentOf(indent + 1) + lines.first())
                for (extra in lines.drop(1)) out += extra
                out[out.size - 1] = out.last() + ","
                for (line in out) append(line + "\n")
            }
            append(indentOf(indent) + ")")
        }
        val trailing: KtExpr.Lambda? = call.trailing
        if (trailing != null) append(renderLambda(trailing, indent, aliases))
    }

    // The parameters between the brace and the arrow: a handler lambda declares the ones its
    // component's parameter passes it, and an empty body with a parameter is `{ p -> }`.
    private fun renderLambda(
        lambda: KtExpr.Lambda,
        indent: Int,
        aliases: Map<String, String>,
    ): String = buildString {
        val head: String =
            if (lambda.params.isEmpty()) "" else " " + lambda.params.joinToString(", ") + " ->"
        if (lambda.body.isEmpty()) {
            // No parameters means no head, and `{ }` inside `} else { }` reads as two tokens where
            // one was written. A lambda that declares parameters and does nothing keeps its head:
            // `{ pressed -> }` is the only way to name them at all.
            append(if (head.isEmpty()) " {}" else " {" + head + " }")
        } else {
            append(" {" + head + "\n")
            for (stmt in lambda.body) append(renderStmt(stmt, indent + 1, aliases) + "\n")
            append(indentOf(indent) + "}")
        }
    }

    // Receiver first, then one entry per line; a chain call wraps its own arguments, and a
    // case-selected entry is spec text its pattern already parenthesised.
    private fun renderChain(chain: KtExpr.Chain, indent: Int, aliases: Map<String, String>): String =
        buildString {
            append(operand(chain.receiver, indent, aliases, KtBinding.Postfix))
            for (call in chain.calls) {
                append("\n" + indentOf(indent + 1) + "." + renderExpr(call, indent + 1, aliases))
            }
        }

    // A chain call: its name, then its arguments inline or expanded, as a call expands.
    private fun renderKtCall(call: KtCall, indent: Int, aliases: Map<String, String>): String {
        val name: String = aliases[call.function.fqn()] ?: call.function.name
        val inline: String = call.args.joinToString(", ") { renderChainArg(it, indent, aliases) }
        if (!inline.contains('\n') && visibleLength(inline) <= formatting.lineWidth) {
            return name + "(" + inline + ")"
        }
        return buildString {
            append(name + "(\n")
            for (arg in call.args) {
                val head: String = if (arg.name == null) "" else arg.name + " = "
                val lines: List<String> =
                    (head + renderExpr(arg.value, indent + 1, aliases)).split('\n')
                val out: MutableList<String> =
                    mutableListOf(indentOf(indent + 1) + lines.first())
                for (extra in lines.drop(1)) out += extra
                out[out.size - 1] = out.last() + ","
                for (line in out) append(line + "\n")
            }
            append(indentOf(indent) + ")")
        }
    }

    private fun renderChainArg(arg: KtArg, indent: Int, aliases: Map<String, String>): String {
        val rendered: String = renderExpr(arg.value, indent, aliases)
        if (arg.name == null) return rendered
        return arg.name + " = " + rendered
    }

    private fun indentOf(indent: Int): String = buildString {
        repeat(indent * formatting.indentWidth) { append(' ') }
    }

    // Members, not locals: exprs and stmt recurse into each other, and local
    // functions cannot forward-reference. State travels in parameters.
    /**
     * An annotation's own name and everything its arguments mention.
     *
     * The arguments are walked because `@ViewModelKey(HomeViewModel::class)` names a class the
     * file has to import; recording only the annotation would compile to a name the file cannot
     * resolve, which is the failure mode this whole collector exists to prevent.
     */
    private fun recordAnnotations(
        annotations: List<KtAnnotation>,
        filePkg: String,
        seen: MutableMap<String, MutableList<KotlinSymbol>>,
    ) {
        for (annotation in annotations) {
            recordSymbol(annotation.symbol, filePkg, seen)
            annotation.args.forEach { collectExprSymbols(it, filePkg, seen) }
        }
    }

    private fun recordSymbol(
        symbol: KotlinSymbol,
        filePkg: String,
        seen: MutableMap<String, MutableList<KotlinSymbol>>,
    ): Unit {
        if (symbol.packageName in policy.defaultPackages) return
        if (symbol.packageName == filePkg) return
        seen.getOrPut(symbol.name) { mutableListOf() } += symbol
    }

    private fun collectExprSymbols(
        expr: KtExpr,
        filePkg: String,
        seen: MutableMap<String, MutableList<KotlinSymbol>>,
    ): Unit {
        if (expr is KtExpr.Ref) recordSymbol(expr.symbol.symbol, filePkg, seen)
        if (expr is KtExpr.Literal) expr.imports.forEach { recordSymbol(it, filePkg, seen) }
        if (expr is KtExpr.Snippet) expr.symbols.forEach { recordSymbol(it, filePkg, seen) }
        if (expr is KtCall) {
            if (expr.imported) recordSymbol(expr.function, filePkg, seen)
            expr.args.forEach { collectExprSymbols(it.value, filePkg, seen) }
        }
        if (expr is KtExpr.Member) collectExprSymbols(expr.receiver, filePkg, seen)
        if (expr is KtExpr.PatternCall) {
            expr.imports.forEach { recordSymbol(it, filePkg, seen) }
            expr.args.forEach { collectExprSymbols(it, filePkg, seen) }
        }
        if (expr is KtExpr.Delegate) {
            expr.operators.forEach { recordSymbol(it, filePkg, seen) }
            collectExprSymbols(expr.holder, filePkg, seen)
        }
        if (expr is KtExpr.Binary) {
            collectExprSymbols(expr.left, filePkg, seen)
            collectExprSymbols(expr.right, filePkg, seen)
        }
        if (expr is KtExpr.Unary) collectExprSymbols(expr.operand, filePkg, seen)
        if (expr is KtExpr.IfElse) {
            collectExprSymbols(expr.cond, filePkg, seen)
            collectExprSymbols(expr.then, filePkg, seen)
            collectExprSymbols(expr.otherwise, filePkg, seen)
        }
        if (expr is KtExpr.StringTemplate) {
            for (part in expr.parts) {
                if (part is KtTemplatePart.Interpolation) collectExprSymbols(part.expr, filePkg, seen)
            }
        }
        if (expr is KtExpr.Lambda) expr.body.forEach { collectStmtSymbols(it, filePkg, seen) }
        if (expr is KtExpr.Call) {
            collectExprSymbols(expr.callee, filePkg, seen)
            expr.args.forEach { collectExprSymbols(it.value, filePkg, seen) }
            expr.trailing?.body?.forEach { collectStmtSymbols(it, filePkg, seen) }
        }
        if (expr is KtExpr.Chain) {
            collectExprSymbols(expr.receiver, filePkg, seen)
            for (call in expr.calls) collectExprSymbols(call, filePkg, seen)
        }
        if (expr is KtExpr.TypeApplication) {
            collectExprSymbols(expr.base, filePkg, seen)
            for (arg in expr.args) collectExprSymbols(arg, filePkg, seen)
        }
        if (expr is KtExpr.Nullable) collectExprSymbols(expr.inner, filePkg, seen)
        if (expr is KtExpr.TypeProjection) collectExprSymbols(expr.inner, filePkg, seen)
        if (expr is KtExpr.FunctionType) {
            expr.params.forEach { collectExprSymbols(it, filePkg, seen) }
            collectExprSymbols(expr.returns, filePkg, seen)
        }
    }

    private fun collectStmtSymbols(
        stmt: KtStmt,
        filePkg: String,
        seen: MutableMap<String, MutableList<KotlinSymbol>>,
    ): Unit = when (stmt) {
        is KtStmt.Expr -> collectExprSymbols(stmt.expr, filePkg, seen)
        is KtStmt.LocalProperty -> {
            collectOptional(stmt.type, filePkg, seen)
            collectOptional(stmt.initializer, filePkg, seen)
            collectOptional(stmt.delegate, filePkg, seen)
        }
        is KtStmt.Assign -> {
            collectExprSymbols(stmt.target, filePkg, seen)
            collectExprSymbols(stmt.value, filePkg, seen)
        }
        // `?: Unit`: a nullable receiver makes `let` return `Unit?`, and this `when` is the
        // return value of a `Unit` function.
        is KtStmt.Return -> stmt.value?.let { collectExprSymbols(it, filePkg, seen) } ?: Unit
        // The subject and every arm value are expressions, and the arm bodies are statements
        // rather than expressions: an arm holds screen calls.
        is KtStmt.When -> {
            collectExprSymbols(stmt.subject, filePkg, seen)
            for (branch in stmt.branches) {
                collectExprSymbols(branch.value, filePkg, seen)
                for (inner in branch.body) collectStmtSymbols(inner, filePkg, seen)
            }
            for (inner in stmt.otherwise.orEmpty()) collectStmtSymbols(inner, filePkg, seen)
        }
        is KtStmt.If -> {
            collectExprSymbols(stmt.cond, filePkg, seen)
            for (inner in stmt.then) collectStmtSymbols(inner, filePkg, seen)
        }
        is KtStmt.Try -> {
            for (inner in stmt.body) collectStmtSymbols(inner, filePkg, seen)
            for (arm in stmt.catches) {
                collectExprSymbols(arm.type, filePkg, seen)
                for (inner in arm.body) collectStmtSymbols(inner, filePkg, seen)
            }
        }
    }

    private fun collectOptional(
        expr: KtExpr?,
        filePkg: String,
        seen: MutableMap<String, MutableList<KotlinSymbol>>,
    ): Unit = expr?.let { collectExprSymbols(it, filePkg, seen) } ?: Unit

    private fun collectSymbols(file: KtFile, seen: MutableMap<String, MutableList<KotlinSymbol>>): Unit {
        for (declaration in file.declarations) collectDeclarationSymbols(declaration, file.pkg, seen)
    }

    // Every path that can hold a symbol, class members included: a type reference or an
    // initial value missed here is an import the emitted file needs and never gets.
    private fun collectDeclarationSymbols(
        declaration: KtDeclaration,
        filePkg: String,
        seen: MutableMap<String, MutableList<KotlinSymbol>>,
    ): Unit {
        when (declaration) {
            is KtDeclaration.Function -> {
                recordAnnotations(declaration.annotations, filePkg, seen)
                declaration.optIns.forEach { recordSymbol(it, filePkg, seen) }
                // The return type, through the same path as a parameter's: a function whose
                // return names a foreign type is an import, and one nothing else in the file
                // spells returns `Flow<String>` with no `Flow` to resolve.
                collectOptional(declaration.type, filePkg, seen)
                for (param in declaration.params) {
                    collectExprSymbols(param.type, filePkg, seen)
                    param.default?.let { collectExprSymbols(it, filePkg, seen) }
                }
                declaration.body.forEach { collectStmtSymbols(it, filePkg, seen) }
            }
            is KtDeclaration.Property -> {
                recordAnnotations(declaration.annotations, filePkg, seen)
                collectOptional(declaration.type, filePkg, seen)
                collectOptional(declaration.initializer, filePkg, seen)
                collectOptional(declaration.delegate, filePkg, seen)
                collectOptional(declaration.getter, filePkg, seen)
                declaration.setter?.forEach { collectStmtSymbols(it, filePkg, seen) }
            }
            is KtDeclaration.Class -> {
                recordAnnotations(declaration.annotations, filePkg, seen)
                declaration.supertype?.let { recordSymbol(it, filePkg, seen) }
                declaration.constructorAnnotation?.let { recordSymbol(it, filePkg, seen) }
                declaration.constructorProperties.forEach {
                    collectDeclarationSymbols(it, filePkg, seen)
                }
                declaration.members.forEach { collectDeclarationSymbols(it, filePkg, seen) }
            }
            is KtDeclaration.Interface -> {
                recordAnnotations(declaration.annotations, filePkg, seen)
                for (supertype in declaration.supertypes) collectExprSymbols(supertype, filePkg, seen)
                declaration.members.forEach { collectDeclarationSymbols(it, filePkg, seen) }
            }
            is KtDeclaration.Object -> {
                recordAnnotations(declaration.annotations, filePkg, seen)
                for (supertype in declaration.supertypes) collectExprSymbols(supertype, filePkg, seen)
                for (member in declaration.members) collectDeclarationSymbols(member, filePkg, seen)
            }
            // An enum's entries are names in this file's own package, so the only symbol an enum
            // can carry is an annotation's.
            is KtDeclaration.Enum -> recordAnnotations(declaration.annotations, filePkg, seen)
        }
    }

    private fun KotlinSymbol.fqn(): String = packageName + "." + name

    private companion object {
        /**
         * `{0}` is an argument position in a `FunctionEmit` pattern.
         *
         * `fillPattern` reads `{key}` for a property instead, and the two are separate grammars:
         * digits only, so a template may also write a block or a trailing lambda and have those
         * braces left alone.
         *
         * **The closing brace is escaped on purpose.** A bare `}` is accepted by the JVM's
         * `java.util.regex` but rejected by Android's ICU-backed one, which is a
         * `PatternSyntaxException` inside a class initializer — the whole generator then fails
         * to load and every screen that touches it dies. No JVM test can see the difference, so
         * the escape is the only thing keeping the pattern portable.
         */
        val Placeholder: Regex = Regex("""\{(\d+)\}""")
    }

    // Import lines plus the alias each conflicting reference renders with.
    private class ImportBlock(val lines: List<String>, val aliases: Map<String, String>)
}
