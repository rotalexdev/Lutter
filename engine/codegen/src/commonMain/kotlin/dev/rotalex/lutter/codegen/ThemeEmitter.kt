package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.schema.component.KotlinSymbol

/**
 * §14.2's theme files: the schemes the document declares, spelled once.
 *
 * The runtime twin builds the same schemes from the same decl, so the role
 * vocabularies here and in `UiScreen` are a pair — a role either side knows and
 * the other does not is two backends drawing different themes, and the
 * conformance fixture is what holds them together.
 */
internal object ThemeEmitter {

    /** The Material 3 colour roles `lightColorScheme`/`darkColorScheme` publish. */
    val ColorRoles: Set<String> = setOf(
        "primary", "onPrimary", "primaryContainer", "onPrimaryContainer", "inversePrimary",
        "secondary", "onSecondary", "secondaryContainer", "onSecondaryContainer",
        "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer",
        "background", "onBackground", "surface", "onSurface", "surfaceVariant", "onSurfaceVariant",
        "surfaceTint", "inverseSurface", "inverseOnSurface",
        "error", "onError", "errorContainer", "onErrorContainer",
        "outline", "outlineVariant", "scrim",
        "surfaceBright", "surfaceContainer", "surfaceContainerHigh", "surfaceContainerHighest",
        "surfaceContainerLow", "surfaceContainerLowest", "surfaceDim",
    )

    /** The Material 3 shape roles `Shapes` publishes. */
    val ShapeRoles: Set<String> = setOf("extraSmall", "small", "medium", "large", "extraLarge")

    /** The Material 3 typography roles `Typography` publishes. */
    val TextRoles: Set<String> = setOf(
        "displayLarge", "displayMedium", "displaySmall",
        "headlineLarge", "headlineMedium", "headlineSmall",
        "titleLarge", "titleMedium", "titleSmall",
        "bodyLarge", "bodyMedium", "bodySmall",
        "labelLarge", "labelMedium", "labelSmall",
    )

    private val CornerRadiusKey: PropertyKey = PropertyKey("cornerRadius")

    private val MaterialThemeSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.material3", "MaterialTheme")
    private val LightSchemeSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.material3", "lightColorScheme")
    private val DarkSchemeSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.material3", "darkColorScheme")
    private val ColorSchemeSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.material3", "ColorScheme")
    private val TypographySymbol: KotlinSymbol = KotlinSymbol("androidx.compose.material3", "Typography")
    private val ShapesSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.material3", "Shapes")
    private val RoundedCornerShapeSymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.foundation.shape", "RoundedCornerShape")
    private val IsSystemInDarkThemeSymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.foundation", "isSystemInDarkTheme")
    private val ComposableSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.runtime", "Composable")
    private val CompositionLocalProviderSymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.runtime", "CompositionLocalProvider")

    /** The token name as an AppTokens field: `brand.accent` reads `brandAccent`. */
    fun fieldName(tokenName: String): String {
        val parts: List<String> = tokenName.split('.', '-', '_').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "token"
        val joined: String = parts.first().lowercase() + parts.drop(1).joinToString("") { part ->
            part.lowercase().replaceFirstChar { it.titlecase() }
        }
        return if (joined.first().isLetter()) joined else "token" + joined.replaceFirstChar { it.titlecase() }
    }

    /** `theme/AppTheme.kt`: the schemes, shapes and typography of [decl], and the wrapper. */
    fun themeFile(planned: PlannedFile, decl: ThemeDecl, header: String?): KtFile {
        val declarations: MutableList<KtDeclaration> = mutableListOf()
        if (decl.colors.isNotEmpty()) {
            declarations += schemeProperty("LightScheme", decl, dark = false)
            declarations += schemeProperty("DarkScheme", decl, dark = true)
        }
        var emittedTypography: Boolean = false
        if (decl.typography.isNotEmpty()) {
            val args: List<KtArg> = decl.typography.entries
                .filter { it.key.value in TextRoles }
                .sortedBy { it.key.value }
                .map { entry ->
                    val emitted: EmittedLiteral = LiteralPrinter.textStyle(entry.value)
                    KtArg(entry.key.value, KtExpr.Snippet(emitted.text, emitted.symbols))
                }
            if (args.isNotEmpty()) {
                emittedTypography = true
                declarations += KtDeclaration.Property(
                    name = "AppTypography",
                    annotations = emptyList(),
                    type = KtExpr.Ref(KtSymbolRef(TypographySymbol)),
                    mutable = false,
                    initializer = KtExpr.Call(KtExpr.Ref(KtSymbolRef(TypographySymbol)), args),
                    delegate = null,
                    getter = null,
                    visibility = "private",
                )
            }
        }
        var emittedShapes: Boolean = false
        if (decl.shapes.isNotEmpty()) {
            val args: List<KtArg> = decl.shapes.entries
                .filter { it.key.value in ShapeRoles }
                .sortedBy { it.key.value }
                .mapNotNull { entry -> shapeArg(entry.key.value, entry.value[CornerRadiusKey]) }
            if (args.isNotEmpty()) {
                emittedShapes = true
                declarations += KtDeclaration.Property(
                    name = "AppShapes",
                    annotations = emptyList(),
                    type = KtExpr.Ref(KtSymbolRef(ShapesSymbol)),
                    mutable = false,
                    initializer = KtExpr.Call(KtExpr.Ref(KtSymbolRef(ShapesSymbol)), args),
                    delegate = null,
                    getter = null,
                    visibility = "private",
                )
            }
        }
        val themeArgs: MutableList<KtArg> = mutableListOf()
        if (decl.colors.isNotEmpty()) {
            themeArgs += KtArg(
                "colorScheme",
                KtExpr.IfElse(
                    KtExpr.Name("darkTheme"),
                    KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "DarkScheme"))),
                    KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "LightScheme"))),
                ),
            )
        }
        if (emittedTypography) {
            themeArgs += KtArg(
                "typography",
                KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "AppTypography"))),
            )
        }
        if (emittedShapes) {
            themeArgs += KtArg(
                "shapes",
                KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "AppShapes"))),
            )
        }
        val providerCall: KtExpr = KtExpr.Call(
            KtExpr.Ref(KtSymbolRef(CompositionLocalProviderSymbol)),
            listOf(
                KtArg(
                    null,
                    KtExpr.Call(
                        KtExpr.Member(
                            KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "LocalAppTokens"))),
                            "provides",
                        ),
                        listOf(
                            KtArg(
                                null,
                                KtExpr.IfElse(
                                    KtExpr.Name("darkTheme"),
                                    KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "DarkAppTokens"))),
                                    KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "LightAppTokens"))),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            KtExpr.Lambda(emptyList(), listOf(KtStmt.Expr(KtExpr.Call(KtExpr.Name("content"), emptyList())))),
        )
        declarations += KtDeclaration.Function(
            name = "AppTheme",
            annotations = listOf(ComposableSymbol.toAnnotation()),
            type = null,
            params = listOf(
                KtParam(
                    "content",
                    KtExpr.Snippet("@Composable () -> Unit", listOf(ComposableSymbol)),
                    null,
                ),
            ),
            body = listOf(
                KtStmt.LocalProperty(
                    name = "darkTheme",
                    type = null,
                    mutable = false,
                    initializer = KtExpr.Call(KtExpr.Ref(KtSymbolRef(IsSystemInDarkThemeSymbol)), emptyList()),
                    delegate = null,
                ),
                KtStmt.Expr(
                    KtExpr.Call(
                        KtExpr.Ref(KtSymbolRef(MaterialThemeSymbol)),
                        themeArgs,
                        KtExpr.Lambda(emptyList(), listOf(KtStmt.Expr(providerCall))),
                    ),
                ),
            ),
        )
        return KtFile(planned.packageName, header, declarations)
    }

    /** `theme/AppTokens.kt`: the class, its light and dark instances, and the local. */
    fun tokensFile(planned: PlannedFile, decl: ThemeDecl, header: String?): KtFile {
        data class Field(val name: String, val type: KotlinSymbol, val light: KtExpr, val dark: KtExpr)

        fun colorExpr(argb: Int): KtExpr {
            val emitted: EmittedLiteral = LiteralPrinter.emit(Value.Color(ColorArgb(argb)))!!
            return KtExpr.Snippet(emitted.text, emitted.symbols)
        }

        fun literalExpr(value: Value): Pair<KotlinSymbol, KtExpr>? {
            val emitted: EmittedLiteral = LiteralPrinter.emit(value) ?: return null
            val symbol: KotlinSymbol = when (value) {
                is Value.Color -> KotlinSymbol("androidx.compose.ui.graphics", "Color")
                is Value.Dp -> KotlinSymbol("androidx.compose.ui.unit", "Dp")
                is Value.Sp -> KotlinSymbol("androidx.compose.ui.unit", "TextUnit")
                is Value.Str, is Value.Url -> KotlinSymbol("kotlin", "String")
                is Value.Bool -> KotlinSymbol("kotlin", "Boolean")
                is Value.Int32 -> KotlinSymbol("kotlin", "Int")
                is Value.Float32 -> KotlinSymbol("kotlin", "Float")
                else -> return null
            }
            return symbol to KtExpr.Snippet(emitted.text, emitted.symbols)
        }

        val fields: MutableList<Field> = mutableListOf()
        for (entry in decl.colors.entries.sortedBy { it.key.value }) {
            if (entry.key.value in ColorRoles) continue
            val light: Int = entry.value.light.argb
            val dark: Int = (entry.value.dark ?: entry.value.light).argb
            fields += Field(
                fieldName(entry.key.value),
                KotlinSymbol("androidx.compose.ui.graphics", "Color"),
                colorExpr(light),
                colorExpr(dark),
            )
        }
        for (entry in decl.custom.entries.sortedBy { it.key.value }) {
            val (symbol, expr) = literalExpr(entry.value) ?: continue
            fields += Field(fieldName(entry.key.value), symbol, expr, expr)
        }
        for (entry in decl.shapes.entries.sortedBy { it.key.value }) {
            if (entry.key.value in ShapeRoles) continue
            val arg: KtArg = shapeArg(entry.key.value, entry.value[CornerRadiusKey]) ?: continue
            val expr: KtExpr = KtExpr.Call(
                KtExpr.Ref(KtSymbolRef(RoundedCornerShapeSymbol)),
                listOf(KtArg(null, arg.value)),
            )
            fields += Field(
                fieldName(entry.key.value),
                KotlinSymbol("androidx.compose.ui.graphics", "Shape"),
                expr,
                expr,
            )
        }
        val constructorProperties: List<KtDeclaration.Property> = fields.map { field ->
            KtDeclaration.Property(
                name = field.name,
                annotations = emptyList(),
                type = KtExpr.Ref(KtSymbolRef(field.type)),
                mutable = false,
                initializer = null,
                delegate = null,
                getter = null,
            )
        }
        fun instance(name: String, pickDark: Boolean): KtDeclaration.Property = KtDeclaration.Property(
            name = name,
            annotations = emptyList(),
            type = KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "AppTokens"))),
            mutable = false,
            initializer = KtExpr.Call(
                KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "AppTokens"))),
                fields.map { field -> KtArg(field.name, if (pickDark) field.dark else field.light) },
            ),
            delegate = null,
            getter = null,
        )
        val declarations: List<KtDeclaration> = listOf(
            KtDeclaration.Class(
                name = "AppTokens",
                annotations = emptyList(),
                members = emptyList(),
                constructorProperties = constructorProperties,
                data = false,
            ),
            instance("LightAppTokens", pickDark = false),
            instance("DarkAppTokens", pickDark = true),
            KtDeclaration.Property(
                name = "LocalAppTokens",
                annotations = emptyList(),
                type = KtExpr.TypeApplication(
                    KtExpr.Ref(
                        KtSymbolRef(KotlinSymbol("androidx.compose.runtime", "ProvidableCompositionLocal")),
                    ),
                    listOf(KtExpr.Ref(KtSymbolRef(KotlinSymbol(planned.packageName, "AppTokens")))),
                ),
                mutable = false,
                initializer = KtExpr.Call(
                    KtExpr.Ref(
                        KtSymbolRef(KotlinSymbol("androidx.compose.runtime", "compositionLocalOf")),
                    ),
                    listOf(
                        KtArg(
                            "policy",
                            KtExpr.Call(
                                KtExpr.Ref(
                                    KtSymbolRef(KotlinSymbol("androidx.compose.runtime", "neverEqualPolicy")),
                                ),
                                emptyList(),
                            ),
                        ),
                        KtArg(
                            "defaultFactory",
                            KtExpr.Lambda(
                                emptyList(),
                                listOf(
                                    KtStmt.Expr(
                                        KtExpr.Ref(
                                            KtSymbolRef(KotlinSymbol(planned.packageName, "LightAppTokens")),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
                delegate = null,
                getter = null,
            ),
        )
        return KtFile(planned.packageName, header, declarations)
    }

    /** `theme/tokens.json`: every declared value, in the export's own spelling. */
    fun tokensJson(decl: ThemeDecl): String {
        fun jsonValue(value: Value): String? = when (value) {
            is Value.Color -> "\"#" + "%08X".format(value.argb.argb) + "\""
            is Value.Dp -> value.v.toString()
            is Value.Sp -> value.v.toString()
            is Value.Str -> "\"" + escapeJson(value.v) + "\""
            is Value.Url -> "\"" + escapeJson(value.v) + "\""
            is Value.Bool -> value.v.toString()
            is Value.Int32 -> value.v.toString()
            is Value.Int64 -> value.v.toString()
            is Value.Float32 -> value.v.toString()
            is Value.Float64 -> value.v.toString()
            else -> null
        }

        fun entries(block: StringBuilder, items: List<Pair<String, String>>): Unit {
            items.forEachIndexed { index, (key, value) ->
                if (index > 0) block.append(",\n")
                block.append("      \"").append(escapeJson(key)).append("\": ").append(value)
            }
            if (items.isNotEmpty()) block.append("\n")
        }

        val out = StringBuilder()
        out.append("{\n")
        out.append("  \"colors\": {\n")
        val colorItems: MutableList<Pair<String, String>> = mutableListOf()
        for (entry in decl.colors.entries.sortedBy { it.key.value }) {
            val light: String = "\"#" + "%08X".format(entry.value.light.argb) + "\""
            val dark: String? = entry.value.dark?.let {
                "\"#" + "%08X".format(it.argb) + "\""
            }
            colorItems += entry.key.value to
                ("{\"light\": " + light + if (dark != null) ", \"dark\": " + dark + "}" else "}")
        }
        entries(out, colorItems)
        out.append("  },\n")
        out.append("  \"typography\": {\n")
        val typeItems: MutableList<Pair<String, String>> = mutableListOf()
        for (entry in decl.typography.entries.sortedBy { it.key.value }) {
            val parts: List<String> = entry.value.entries.sortedBy { it.key.value }
                .mapNotNull { (key, value) -> jsonValue(value)?.let { "\"" + escapeJson(key.value) + "\": " + it } }
            typeItems += entry.key.value to parts.joinToString(", ", "{", "}")
        }
        entries(out, typeItems)
        out.append("  },\n")
        out.append("  \"shapes\": {\n")
        val shapeItems: MutableList<Pair<String, String>> = decl.shapes.entries
            .sortedBy { it.key.value }
            .mapNotNull { entry ->
                val radius: Value = entry.value[CornerRadiusKey] ?: return@mapNotNull null
                jsonValue(radius)?.let { entry.key.value to "{\"cornerRadius\": " + it + "}" }
            }
            .toMutableList()
        entries(out, shapeItems)
        out.append("  },\n")
        out.append("  \"custom\": {\n")
        val customItems: MutableList<Pair<String, String>> = decl.custom.entries
            .sortedBy { it.key.value }
            .mapNotNull { entry -> jsonValue(entry.value)?.let { entry.key.value to it } }
            .toMutableList()
        entries(out, customItems)
        out.append("  }\n")
        out.append("}\n")
        return out.toString()
    }

    private fun schemeProperty(name: String, decl: ThemeDecl, dark: Boolean): KtDeclaration.Property {
        val args: List<KtArg> = decl.colors.entries
            .filter { it.key.value in ColorRoles }
            .sortedBy { it.key.value }
            .map { entry ->
                val argb: Int = (if (dark) entry.value.dark ?: entry.value.light else entry.value.light).argb
                val emitted: EmittedLiteral = LiteralPrinter.emit(Value.Color(ColorArgb(argb)))!!
                KtArg(entry.key.value, KtExpr.Snippet(emitted.text, emitted.symbols))
            }
        val function: KotlinSymbol = if (dark) DarkSchemeSymbol else LightSchemeSymbol
        return KtDeclaration.Property(
            name = name,
            annotations = emptyList(),
            type = KtExpr.Ref(KtSymbolRef(ColorSchemeSymbol)),
            mutable = false,
            initializer = KtExpr.Call(KtExpr.Ref(KtSymbolRef(function)), args),
            delegate = null,
            getter = null,
            visibility = "private",
        )
    }

    private fun shapeArg(role: String, radius: Value?): KtArg? {
        val dp: Value.Dp = radius as? Value.Dp ?: return null
        val emitted: EmittedLiteral = LiteralPrinter.emit(dp) ?: return null
        return KtArg(
            role,
            KtExpr.Call(
                KtExpr.Ref(KtSymbolRef(RoundedCornerShapeSymbol)),
                listOf(KtArg(null, KtExpr.Snippet(emitted.text, emitted.symbols))),
            ),
        )
    }

    private fun escapeJson(text: String): String = buildString {
        for (ch in text) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }
}
