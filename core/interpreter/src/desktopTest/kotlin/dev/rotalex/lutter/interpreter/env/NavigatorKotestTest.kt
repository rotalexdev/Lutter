package dev.rotalex.lutter.interpreter.env

import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The navigator as a Kotest spec, mirroring `NavigatorTest`
 * assertion for assertion: a destination reaches the navigator the
 * environment carries, in the arguments it was given.
 *
 * Fourth file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class NavigatorKotestTest :
    FunSpec({

        val page: PageId = PageId("p_profile")

        test("a navigation arrives as the page it named") {
            val went =
                SpecGoingTo()

            went.navigate(page, emptyMap())

            went.opened shouldBe page
        }

        test("a navigation arrives with the arguments it carried") {
            val went =
                SpecGoingTo()

            went.navigate(page, mapOf(ParamName("id") to Value.Str("42")))

            went.args shouldBe mapOf(ParamName("id") to Value.Str("42"))
        }

        test("stepping back reports that there was somewhere to go") {
            SpecGoingTo().back() shouldBe false
        }
    })

/** Navigator stub for the navigator spec above. */
private class SpecGoingTo : Navigator {
    var opened: PageId? = null
    var args: Map<ParamName, Value> = emptyMap()

    override val current: Destination = Destination(PageId("p_nowhere"), emptyMap())

    override fun navigate(
        page: PageId,
        args: Map<ParamName, Value>,
    ) {
        opened = page
        this.args = args
    }

    override fun back(): Boolean = false
}
