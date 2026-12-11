[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
<!-- ALL-CONTRIBUTORS-BADGE:START - Do not remove or modify this section -->
[![All Contributors](https://img.shields.io/badge/all_contributors-5-orange.svg?style=flat-square)](#contributors-)
<!-- ALL-CONTRIBUTORS-BADGE:END -->

# Quarkus - Jackson Jq

[`jq`](https://stedolan.github.io/jq/) is a very popular JSON processor.
[Jackson JQ](https://github.com/eiiches/jackson-jq) is an implementation of this processor in Java, and now you can
integrate it in your Quarkus application!

> **⚠️** Version 3.x.x of this extension (`main` branch) supports Quarkus 4 and Jackson Jq 2.x.x.

## Getting Started

Simply add the dependency to your Quarkus project:

```xml
<dependency>
  <groupId>io.quarkiverse.jackson-jq</groupId>
  <artifactId>quarkus-jackson-jq</artifactId>
</dependency>
```

Then you can simply use the `jackson-jq`'s
[`Environment`](https://github.com/eiiches/jackson-jq/blob/develop/2.x/examples/MinimalTest.java) bean in
your services. For example:

```java
@Path("/jackson-jq")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class JacksonJqResource {

    @Inject
    Environment<JsonNode> environment;

    @POST
    public List<JsonNode> parse(Document document) throws JsonQueryException {
        final JsonQuery query = environment.compile(document.expression);
        List<JsonNode> out = new ArrayList<>();
        query.apply(document.document, out::add);
        return out;
    }
}
```

The injected `Environment` is a single instance shared by the whole application, configured by this extension (the jq
version, the excluded functions and the [extra modules](#jackson-jq-extra-modules)). It is meant for the cases where the
expressions are self-contained and do not need any value, other than the input document, provided by your application.
Such expressions can use all the jq functions and operators, and they can also use variables, as long as they are
defined by the expression itself, for example:

```jq
. as $order | $order.items | map(.price * $order.discount) | add
```

```jq
reduce .[] as $item (0; . + $item.amount)
```

What this `Environment` does not have are variables and constants defined **outside** the expression, i.e. values that
are given by your application and are available to every expression, like `$tenant` or `$currency`. An expression
that references one of them, for example `.amount * $rate`, is rejected with a `JsonQueryException` because that
variable is not defined. To support such cases you must create a customized environment with the
`EnvironmentBuilderFactory`, as explained in the next section.

### Customizing the Environment

For more elaborate expressions that need predefined variables or constants, or your own functions or modules, do not use
the injected `Environment`. Inject the `EnvironmentBuilderFactory` instead and create your own customized
`Environment` with it. Every call to `newBuilder()` returns a new jackson-jq
[`EnvironmentBuilder`](https://github.com/eiiches/jackson-jq/blob/develop/2.x/examples/MinimalTest.java) that already
includes everything this extension provides (the configured jq version, the excluded functions, the extra modules and
the functions found in the classpath), so you only have to add what you need and build it:

```java
@ApplicationScoped
public class MyJqService {

    private final Environment<JsonNode> environment;

    MyJqService(EnvironmentBuilderFactory environmentBuilderFactory, ObjectMapper mapper) {
        this.environment = environmentBuilderFactory.newBuilder()
                .defineConstant("tenant", mapper.createObjectNode().stringNode("acme"))
                .build();
    }

    public List<JsonNode> evaluate(String expression, JsonNode document) throws JsonQueryException {
        return environment.compile(expression).apply(document);
    }
}
```

The builders are independent: what is added to one of them is not visible in the others, nor in the injected
`Environment`. The built `Environment` can be kept and reused.

## Jackson Jq Extra Modules

By default, this extension already includes the following extra modules, so there is no need to add them to your project.
They were chosen to maximize the available functionality and keep backward compatibility, while keeping the execution
safe and in-memory: modules that access the file system, the network or the operating system (e.g. `fs`, `http`,
`os`) are **not** included.

| Dependency                      | Import path          | Provides                                              |
|---------------------------------|----------------------|-------------------------------------------------------|
| `jackson-jq-ext-module-uuid`    | `jackson-jq/uuid`    | `uuid3`, `uuid4` and `uuid5` functions.               |
| `jackson-jq-ext-module-time`    | `jackson-jq/time`    | `strftime`, `strptime` and `timestamp` functions.     |
| `jackson-jq-ext-module-uri`     | `jackson-jq/uri`     | `uriparse` and `uridecode` functions.                 |
| `jackson-jq-ext-module-random`  | `jackson-jq/random`  | `random` function.                                    |
| `jackson-jq-regex-impl-joni`    | none                 | Regular expression engine (Joni) used by the jq regular expression functions, such as `test`, `match`, `capture`, `scan`, `split`, `sub` and `gsub`. It requires no import. |

The modules with an import path must be imported in the jq expression before using their functions, for example:

```jq
import "jackson-jq/uuid" as uuid; uuid::uuid4
```

Since these modules are included by default, any function of them can be removed with the
[`excludes`](#excluding-functions) configuration property, for example to disable the non-deterministic ones
(`uuid4`, `random`).

You can find more information on additional modules in: [extra module](https://github.com/eiiches/jackson-jq/blob/develop/2.x/docs/modules/README.md).

## Configuration

| Property                                | Default | Description                                                                                                                  |
|-----------------------------------------|---------|------------------------------------------------------------------------------------------------------------------------------|
| `quarkus.jackson.jq.functions.version`  | `1.8.2` | The supported jq version.                                                                                                    |
| `quarkus.jackson.jq.functions.excludes` |         | Comma-separated list of function names to exclude from the jq environment. See [Excluding functions](#excluding-functions). |

Both properties are fixed at build time.

### Excluding functions

Use `quarkus.jackson.jq.functions.excludes` to remove functions from the jq environment, for example to prevent
expressions from calling `now` or from generating random values:

```properties
quarkus.jackson.jq.functions.excludes=now,@text,uuid3
```

Things to keep in mind:

- Functions are excluded **by name, regardless of their arity**.
- A query that calls an excluded function fails to compile with a `JsonQueryException`, e.g.
  `Function now/0 does not exist`.
- Other jq functions that are defined in terms of an excluded one can also stop working.

## Adding Custom functions

The extension support adding custom functions to the jq engine, as example, to add a function that accept one or two parameters:

```java
import java.util.List;
import java.util.Locale;

import net.thisptr.jackson.jq.v2.json.JsonProvider;
import net.thisptr.jackson.jq.v2.spi.BindContext;
import net.thisptr.jackson.jq.v2.spi.Expression;
import net.thisptr.jackson.jq.v2.spi.Function;
import net.thisptr.jackson.jq.v2.spi.RuntimeContext;
import net.thisptr.jackson.jq.v2.spi.annotations.FunctionRegistration;
import net.thisptr.jackson.jq.v2.spi.exception.JsonQueryException;
import net.thisptr.jackson.jq.v2.spi.path.UntrackedPath;

/**
 * Greets a name in a given language.
 * <ul>
 * <li>{@code myGreet(name)} greets in English.</li>
 * <li>{@code myGreet(lang; name)} greets in the given language: "EN", "ES", or "IT". Unknown languages are
 * treated as "EN".</li>
 * </ul>
 */
@FunctionRegistration(name = "myGreet", nargs = 1)
@FunctionRegistration(name = "myGreet", nargs = 2)
public class MyGreetFunction implements Function {

    @Override
    public <Context extends RuntimeContext, JsonNode> Expression<Context, JsonNode> bind(BindContext<JsonNode> bindCtx,
                                                                                         List<Expression<Context, JsonNode>> args) throws JsonQueryException {
        JsonProvider<JsonNode> json = bindCtx.getJsonProvider();

        return (ctx, in, ipath, output) -> {
            if (args.size() == 1) {
                args.get(0).apply(ctx, in, UntrackedPath.getInstance(),
                        (name, p) -> output.emit(greet(json, "EN", name), UntrackedPath.getInstance()));
            } else {
                args.get(0).apply(ctx, in, UntrackedPath.getInstance(),
                        (lang, p1) -> args.get(1).apply(ctx, in, UntrackedPath.getInstance(),
                                (name, p2) -> output.emit(greet(json, text(json, lang), name), UntrackedPath.getInstance())));
            }
        };
    }

    private static <JsonNode> JsonNode greet(JsonProvider<JsonNode> json, String lang, JsonNode name) {
        final String greeting = switch (lang.toUpperCase(Locale.ROOT)) {
            case "ES" -> "Hola";
            case "IT" -> "Ciao";
            default -> "Hello"; // "EN" and any unknown language
        };
        return json.createString(greeting + ", " + text(json, name) + "!");
    }

    // strings are used as-is, anything else is rendered as JSON
    private static <JsonNode> String text(JsonProvider<JsonNode> json, JsonNode value) {
        return json.isString(value) ? json.getString(value) : json.format(value);
    }
}
```

You must add the following ServiceLoader configuration file to your project referring the given function.

````
src/main/resources/META-INF/services/net.thisptr.jackson.jq.v2.spi.Function
````
and configure the given function implementation class.
````
io.quarkiverse.jackson.jq.it.MyGreetFunction
````

The function will then be available to any jq expression i.e.

```shell
.items[] | myGreet("EN"; "Bob")
```

## Migrating from 2.x

Custom functions annotated with `@JqFunction` must be migrated to `@FunctionRegistration`.
See the `myGreet` function in the [Adding Custom functions](#adding-custom-functions) section for an example of the new style.

### Breaking change: `EnvironmentSupplier` was removed

The `io.quarkiverse.jackson.jq.EnvironmentSupplier` bean, which was available in the development builds of the `main`
branch (the Quarkus 4 and Jackson Jq 2.x.x line) and returned the `Environment` with `environmentSupplier.get()`,
**was removed**. This is a breaking change: applications that inject it will no longer compile or start. Migrate them as
follows:

* If you only used `environmentSupplier.get()` to run expressions, inject the `Environment<JsonNode>` directly. It is the
  same single shared instance that the supplier returned:

  ```java
  // Before
  @Inject
  EnvironmentSupplier environmentSupplier;
  ... environmentSupplier.get().compile(expression) ...

  // After
  @Inject
  Environment<JsonNode> environment;
  ... environment.compile(expression) ...
  ```

* If you need to customize the `Environment`, e.g. to add variables, constants, functions or modules, inject the
  `EnvironmentBuilderFactory` and create your own, see [Customizing the Environment](#customizing-the-environment).

## Considerations

Underneath, this extension uses `jackson-jq`, so the
same [limitations and capabilities](https://github.com/eiiches/jackson-jq#implementation-status)
of that library also applies here.

If you encounter any bugs or have any questions, please feel free to open an issue.

## Contributors ✨

Thanks goes to these wonderful people ([emoji key](https://allcontributors.org/docs/en/emoji-key)):

<!-- ALL-CONTRIBUTORS-LIST:START - Do not remove or modify this section -->
<!-- prettier-ignore-start -->
<!-- markdownlint-disable -->
<table>
  <tbody>
    <tr>
      <td align="center" valign="top" width="14.28%"><a href="https://ricardozanini.medium.com/"><img src="https://avatars.githubusercontent.com/u/1538000?v=4?s=100" width="100px;" alt="Ricardo Zanini"/><br /><sub><b>Ricardo Zanini</b></sub></a><br /><a href="https://github.com/quarkiverse/quarkus-jackson-jq/commits?author=ricardozanini" title="Code">💻</a> <a href="#maintenance-ricardozanini" title="Maintenance">🚧</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://github.com/eiiches"><img src="https://avatars.githubusercontent.com/u/230747?v=4?s=100" width="100px;" alt="Eiichi Sato"/><br /><sub><b>Eiichi Sato</b></sub></a><br /><a href="https://github.com/quarkiverse/quarkus-jackson-jq/pulls?q=is%3Apr+reviewed-by%3Aeiiches" title="Reviewed Pull Requests">👀</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://lburgazzoli.github.io"><img src="https://avatars.githubusercontent.com/u/1868933?v=4?s=100" width="100px;" alt="Luca Burgazzoli"/><br /><sub><b>Luca Burgazzoli</b></sub></a><br /><a href="https://github.com/quarkiverse/quarkus-jackson-jq/commits?author=lburgazzoli" title="Code">💻</a></td>
      <td align="center" valign="top" width="14.28%"><a href="https://majiehong.com"><img src="https://avatars.githubusercontent.com/u/1061229?v=4?s=100" width="100px;" alt="Jiehong"/><br /><sub><b>Jiehong</b></sub></a><br /><a href="https://github.com/quarkiverse/quarkus-jackson-jq/commits?author=Jiehong" title="Code">💻</a></td>
      <td align="center" valign="top" width="14.28%"><a href="http://thegreatapi.com"><img src="https://avatars.githubusercontent.com/u/11776454?v=4?s=100" width="100px;" alt="Helber Belmiro"/><br /><sub><b>Helber Belmiro</b></sub></a><br /><a href="https://github.com/quarkiverse/quarkus-jackson-jq/commits?author=hbelmiro" title="Code">💻</a></td>
    </tr>
  </tbody>
</table>

<!-- markdownlint-restore -->
<!-- prettier-ignore-end -->

<!-- ALL-CONTRIBUTORS-LIST:END -->

This project follows the [all-contributors](https://github.com/all-contributors/all-contributors) specification. Contributions of any kind welcome!
