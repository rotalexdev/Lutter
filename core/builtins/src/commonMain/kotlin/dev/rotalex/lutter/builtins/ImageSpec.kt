package dev.rotalex.lutter.builtins

import dev.rotalex.lutter.builtins.enums.ContentScaleSpec
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EditorHints
import dev.rotalex.lutter.schema.component.EmitCase
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop

/**
 * The `m3.Image` spec: a resource reference drawn as a bitmap.
 *
 * `source` is a `Str` property whose value is a `Value.Ref(kind=resource, id)` — the
 * reference shape table gives the resource/image row. Declaring
 * [PropertySpec.resourceKind] is what makes the shape legal: a spec that names a resource
 * kind accepts a resource reference where its type is `Str`, validation checks the
 * reference exists (`ReferencePass`) and that the kind matches (SchemaPass), and the RUNTIME
 * resolves the reference through the environment's `ResourceProvider` at render time.
 * GENERATED code emits `Res.drawable.<name>` through compose-resources.
 */
public object ImageSpec {
    /**
     * The image to draw: a resource reference.
     *
     * Required: an image without a source draws nothing, and the resource reference is
     * the only shape the plan gives this row.
     */
    public val source: PropertySpec<String> =
        prop(
            "source",
            TypeRef.Str,
            required = true,
            resourceKind = ResourceKind.Image,
            editor = EditorHints.ResourcePicker,
        )

    /**
     * The accessibility text for the image, or nothing.
     *
     * Material's `contentDescription: String?`, absent when the node carries no label.
     * Unlike most optionals the parameter cannot be omitted at the call site (Foundation's
     * `Image` gives it no default), so the binding spells the absent label as `null` through
     * a catch-all emission case.
     */
    public val contentDescription: PropertySpec<String> =
        prop("contentDescription", TypeRef.Str, editor = EditorHints.Text(multiline = true))

    /** How the image fills its box, Compose's `ContentScale.Fit` as the default. */
    public val fit: PropertySpec<String> = prop("fit", ContentScaleSpec.Type, editor = EditorHints.Choice())

    /** The spec renderers, validation and codegen share. */
    public val spec: ComponentSpec =
        componentSpec(ComponentType("m3.Image"), version = 1) {
            metadata(displayName = "Image", category = Category.Basic)
            property(source)
            property(contentDescription)
            property(fit)
            composeCall(KotlinSymbol("androidx.compose.foundation", "Image")) {

                param("painter", from = source, emit = ValueEmit.Resource)

                param(
                    "contentDescription",
                    from = contentDescription,
                    emit =
                        ValueEmit.Cases(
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
