import lutter.modulegraph.DeclaredGraph
import lutter.modulegraph.ModuleGraphRules
import lutter.modulegraph.SelfTestModuleGraphTask
import lutter.modulegraph.VerifyModuleGraphTask
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.language.base.plugins.LifecycleBasePlugin

/**
 * Every project dependency [module] declares in one of [configurationNames].
 *
 * Declarations only, never resolution: resolving configurations just to check a name would
 * download the world. A configuration this build does not have contributes nothing rather
 * than failing, because the two module classes declare in different ones and neither should
 * have to know about the other's vocabulary.
 */
fun edgesOf(module: Project, configurationNames: Set<String>): Set<String> =
    configurationNames.flatMapTo(mutableSetOf()) { configurationName ->
        module.configurations.findByName(configurationName)
            ?.allDependencies
            ?.filterIsInstance<ProjectDependency>()
            ?.map { it.path }
            .orEmpty()
    }

/**
 * Reads the *declared* project dependencies of every subproject, split by scope.
 *
 * Two maps rather than one because the scanner has to know which scope an edge came from:
 * a `commonTestImplementation` edge is held to `ALLOWED_IN_TESTS` and a `commonMain*` edge
 * is not, and a scanner that flattened them could not tell the two apart.
 *
 * Only projects that have a build file are read. Gradle creates an intermediate project for
 * every directory that has children, so `:engine`, `:tools`, `:integration` and `:samples`
 * exist as projects even though nothing configures them. They are containers, not modules,
 * and treating them as unknown modules would make the check fail on a build that is correct.
 */
fun readDeclaredGraph(): DeclaredGraph =
    DeclaredGraph(
        main = subprojects
            .filter { it.buildFile.exists() }
            .associate { it.path to edgesOf(it, ModuleGraphRules.MAIN_SCOPED_CONFIGURATIONS) },
        test = subprojects
            .filter { it.buildFile.exists() }
            .associate { it.path to edgesOf(it, ModuleGraphRules.TEST_SCOPED_CONFIGURATIONS) },
    )

val verifyModuleGraph = tasks.register<VerifyModuleGraphTask>("verifyModuleGraph") {

    checkedModules.set(ModuleGraphRules.ALLOWED.keys.sorted())
    violations.set(emptyList<String>())
}

val selfTestModuleGraph = tasks.register<SelfTestModuleGraphTask>("selfTestModuleGraph") {
    badGraphDescription.set(":engine:model -> :engine:runtime")
    cleanGraphDescription.set("a legal graph (model <- schema, builtins-compose -> runtime, builtins)")
    harnessGraphDescription.set("a commonMain edge to :engine:test-support")
    testScopedHarnessDescription.set(":engine:serialization -> :engine:test-support in commonTest")
}

val checkTask = tasks.named(LifecycleBasePlugin.CHECK_TASK_NAME)

gradle.projectsEvaluated {
    val declared = readDeclaredGraph()

    verifyModuleGraph.configure {
        checkedModules.set((declared.main.keys + declared.test.keys).sorted())
        violations.set(ModuleGraphRules.validate(declared))
    }

    checkTask.configure {
        dependsOn(verifyModuleGraph)
    }
}
