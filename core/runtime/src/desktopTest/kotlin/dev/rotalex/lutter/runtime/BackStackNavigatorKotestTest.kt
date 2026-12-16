package dev.rotalex.lutter.runtime

import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The back stack navigator as a Kotest spec, mirroring
 * `BackStackNavigatorTest` assertion for assertion.
 *
 * Third file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class BackStackNavigatorKotestTest :
    FunSpec({

        val home = PageId("p_home")
        val profile = PageId("p_profile")

        fun pushed(): BackStackNavigator =
            BackStackNavigator(home).apply { navigate(profile, emptyMap()) }

        test("a navigator starts on the page it was given") {
            BackStackNavigator(home).current.page shouldBe home
        }

        test("a navigation puts the page it was given on top") {
            val navigator =
                BackStackNavigator(home)

            navigator.navigate(profile, emptyMap())

            navigator.current.page shouldBe profile
        }

        test("a navigation carries the arguments it was given") {
            val navigator =
                BackStackNavigator(home)

            navigator.navigate(profile, mapOf(ParamName("id") to Value.Str("42")))

            navigator.current.args shouldBe mapOf(ParamName("id") to Value.Str("42"))
        }

        test("a caller that changes the map it passed does not change the destination") {
            val navigator =
                BackStackNavigator(home)
            val args =
                mutableMapOf(ParamName("id") to Value.Str("42"))

            navigator.navigate(profile, args)
            args[ParamName("id")] = Value.Str("43")

            navigator.current.args shouldBe mapOf(ParamName("id") to Value.Str("42"))
        }

        test("a page the navigator has never heard of is pushed like any other") {
            val navigator =
                BackStackNavigator(home)

            navigator.navigate(PageId("p_nowhere"), emptyMap())

            navigator.current.page shouldBe PageId("p_nowhere")
        }

        test("stepping back at the root reports there was nowhere to go") {
            BackStackNavigator(home).back() shouldBe false
        }

        test("stepping back at the root leaves the page alone") {
            val navigator =
                BackStackNavigator(home)

            navigator.back()

            navigator.current.page shouldBe home
        }

        test("stepping back after a navigation reports there was somewhere to go") {
            val navigator =
                pushed()

            navigator.back() shouldBe true
        }

        test("stepping back pops to the page underneath") {
            val navigator =
                pushed()

            navigator.back()

            navigator.current.page shouldBe home
        }

        test("a second back at the root refuses again") {
            val navigator =
                pushed()

            navigator.back()

            navigator.back() shouldBe false
        }
    })
