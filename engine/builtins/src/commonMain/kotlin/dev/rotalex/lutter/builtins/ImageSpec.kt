package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.builtins.enums.ContentScaleSpec
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EmitCase
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop

/**
 * The `m3.Image` spec: a resource reference drawn as a bitmap (§10:795's resource row).
 *
 * `source` is a `Str` property whose value is a `Value.Ref(kind=resource, id)` — the
 * reference shape §10:795's table gives the resource/image row. Declaring
 * [PropertySpec.resourceKind] is what makes the shape legal: a spec that names a resource
 * kind accepts a resource reference where its type is `Str`, validation checks the
 * reference exists (`ReferencePass`) and that the kind matches (SchemaPass), and the RUNTIME
 * resolves the reference through the environment's `ResourceProvider` at render time.
 * GENERATED code emits `Res.drawable.<name>` through compose-resources (§20:1598's
 * ResourceStrategy).
 */
public object ImageSpec {

    /**
     * The image to draw: a resource reference.
     *
     * Required: an image without a source draws nothing, and the resource reference is
     * the only shape the plan gives this row.
     */
    public val source: PropertySpec<String> =
        prop("source", TypeRef.Str, required = true, resourceKind = ResourceKind.Image)

    /**
     * The accessibility text for the image, or nothing.
     *
     * Material's `contentDescription: String?`, absent when the node carries no label.
     * Unlike most optionals the parameter cannot be omitted at the call site (Foundation's
     * `Image` gives it no default), so the binding spells the absent label as `null` through
     * a catch-all emission case.
     */
    public val contentDescription: PropertySpec<String> =
        prop("contentDescription", TypeRef.Str)

    /** How the image fills its box, Compose's `ContentScale.Fit` as the default. */
    public val fit: PropertySpec<String> = prop("fit", ContentScaleSpec.Type)

    /** The spec renderers, validation and codegen share. */
    public val spec: ComponentSpec = componentSpec(ComponentType("m3.Image"), version = 1) {
        metadata(displayName = "Image", category = Category.Basic)
        property(source)
        property(contentDescription)
        property(fit)
        composeCall(KotlinSymbol("androidx.compose.foundation", "Image")) {
            // Material 3 has no Image of its own — the call is Foundation's, whose Kotlin
            // parameters differ from this spec's document names: the source prop binds
            // `painter` (spelled painterResource(Res.drawable.<name>) by the resource
            // strategy — a painter, not a bitmap), and the fit prop binds `contentScale`.
            param("painter", from = source, emit = ValueEmit.Resource)
            // Foundation's `Image(painter, contentDescription, ...)` has no default for the
            // description, so omitting the parameter (the usual optional spelling) does not
            // compile: the catch-all case spells the null the renderer draws instead. The
            // fuzz batch caught exactly this on seeds whose documents label no image.
            param(
                "contentDescription",
                from = contentDescription,
                emit = ValueEmit.Cases(
                    listOf(
                        EmitCase(setOf(contentDescription.key), "{contentDescription}"),
                        EmitCase(emptySet(), "null"),
                    ),
                ),
            )
            param("contentScale", from = fit)
        }
    }
}
