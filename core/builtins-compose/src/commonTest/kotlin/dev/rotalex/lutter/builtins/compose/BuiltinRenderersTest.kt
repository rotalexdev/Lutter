package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.builtins.BottomSheetSpec
import dev.rotalex.lutter.builtins.BoxSpec
import dev.rotalex.lutter.builtins.BoxWithConstraintsSpec
import dev.rotalex.lutter.builtins.ButtonSpec
import dev.rotalex.lutter.builtins.CardSpec
import dev.rotalex.lutter.builtins.CheckboxSpec
import dev.rotalex.lutter.builtins.ColumnSpec
import dev.rotalex.lutter.builtins.DialogSpec
import dev.rotalex.lutter.builtins.DividerSpec
import dev.rotalex.lutter.builtins.FlowColumnSpec
import dev.rotalex.lutter.builtins.FlowRowSpec
import dev.rotalex.lutter.builtins.IconSpec
import dev.rotalex.lutter.builtins.ImageSpec
import dev.rotalex.lutter.builtins.LazyColumnSpec
import dev.rotalex.lutter.builtins.LazyRowSpec
import dev.rotalex.lutter.builtins.NavigationBarSpec
import dev.rotalex.lutter.builtins.NavigationDrawerSpec
import dev.rotalex.lutter.builtins.NavigationItemSpec
import dev.rotalex.lutter.builtins.NavigationRailSpec
import dev.rotalex.lutter.builtins.ProgressIndicatorSpec
import dev.rotalex.lutter.builtins.RadioButtonSpec
import dev.rotalex.lutter.builtins.RowSpec
import dev.rotalex.lutter.builtins.ScaffoldSpec
import dev.rotalex.lutter.builtins.SliderSpec
import dev.rotalex.lutter.builtins.SlotOutletSpec
import dev.rotalex.lutter.builtins.SpacerSpec
import dev.rotalex.lutter.builtins.SurfaceSpec
import dev.rotalex.lutter.builtins.SwitchSpec
import dev.rotalex.lutter.builtins.TextFieldSpec
import dev.rotalex.lutter.builtins.TextSpec
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Wiring only: every renderer registered, misses still null. No composition harness yet. */
class BuiltinRenderersTest {

    @Test
    fun `the runtime pair wires every builtin renderer`() {
        val registry = RendererRegistryBuilder()
            .apply { registerBuiltinRenderers() }
            .build()

        assertNotNull(registry[ColumnSpec.spec.type])
        assertNotNull(registry[RowSpec.spec.type])
        assertNotNull(registry[BoxSpec.spec.type])
        assertNotNull(registry[SpacerSpec.spec.type])
        assertNotNull(registry[DividerSpec.spec.type])
        assertNotNull(registry[ProgressIndicatorSpec.spec.type])
        assertNotNull(registry[IconSpec.spec.type])
        assertNotNull(registry[TextSpec.spec.type])
        assertNotNull(registry[ButtonSpec.spec.type])
        assertNotNull(registry[TextFieldSpec.spec.type])
        assertNotNull(registry[CheckboxSpec.spec.type])
        assertNotNull(registry[SwitchSpec.spec.type])
        assertNotNull(registry[RadioButtonSpec.spec.type])
        assertNotNull(registry[SliderSpec.spec.type])
        assertNotNull(registry[ImageSpec.spec.type])
        assertNotNull(registry[FlowRowSpec.spec.type])
        assertNotNull(registry[FlowColumnSpec.spec.type])

        assertNotNull(registry[LazyColumnSpec.spec.type])
        assertNotNull(registry[LazyRowSpec.spec.type])
        assertNotNull(registry[CardSpec.spec.type])

        assertNotNull(registry[SlotOutletSpec.spec.type])
        assertNotNull(registry[SurfaceSpec.spec.type])
        assertNotNull(registry[BoxWithConstraintsSpec.spec.type])

        assertNotNull(registry[DialogSpec.spec.type])
        assertNotNull(registry[BottomSheetSpec.spec.type])
        assertNotNull(registry[ScaffoldSpec.spec.type])
        assertNotNull(registry[NavigationBarSpec.spec.type])
        assertNotNull(registry[NavigationRailSpec.spec.type])
        assertNotNull(registry[NavigationDrawerSpec.spec.type])
        assertNotNull(registry[NavigationItemSpec.spec.type])

        assertEquals(30, registry.types().size)
    }
}
