# buckingham-mcp

An [MCP](https://modelcontextprotocol.io) (Model Context Protocol) server that checks whether a physics equation is **dimensionally consistent**.
An LLM that derives or rewrites a formula can send it here, get both sides reduced to SI base units, and learn precisely what is wrong when they don't match.

```
d = 1/2 * g * t^3      {d: m, g: m/s^2, t: s}
→ left side [L] (m), right side [L][T] (m*s): a factor [T]^-1 is missing (or an exponent is wrong)
```

Dimensions are computed by a small built-in engine (exact rational exponents over the 7 SI base dimensions), not by a units library.
The server uses the official [MCP Java SDK](https://github.com/modelcontextprotocol/java-sdk) over stdio.

## Install

Pick one. All three run the same server on stdio.

**Release jar** (needs a JRE 21): download `buckingham-mcp-<version>.jar` from the [Releases](https://github.com/askeita/buckingham-mcp/releases) page and run `java -jar buckingham-mcp-<version>.jar`.

**Docker** (no Java needed; `-i` keeps stdin open, which stdio needs):

```
docker run -i --rm ghcr.io/askeita/buckingham-mcp:latest
docker run --rm ghcr.io/askeita/buckingham-mcp:latest check "E = m * c^2" E=J m=kg c=m/s     # command line mode
```

**From source** (JDK 21 and Maven):

```
mvn package
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar        # MCP server on stdio
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar --version
```

Releases are built by pushing a tag `vX.Y.Z`: the workflow sets the version from the tag, runs the tests, attaches the jar to a GitHub release and pushes the image to `ghcr.io`.

### Client configuration

Claude Desktop (`claude_desktop_config.json`):

```json
{ "mcpServers": { "buckingham": { "command": "java", "args": ["-jar", "/path/to/buckingham-mcp-0.1.0-SNAPSHOT.jar"] } } }
```

VS Code (`.vscode/mcp.json`):

```json
{ "servers": { "buckingham": { "type": "stdio", "command": "java", "args": ["-jar", "/path/to/buckingham-mcp-0.1.0-SNAPSHOT.jar"] } } }
```

With Docker instead of a local jar (either client):

```json
{ "mcpServers": { "buckingham": { "command": "docker", "args": ["run", "-i", "--rm", "ghcr.io/askeita/buckingham-mcp:latest"] } } }
```

Only the stdio transport is provided; remote (HTTP) clients need a stdio bridge such as `mcp-proxy`.

### Command line

The same engine is available without an MCP client. Exit code: `0` balanced, `1` not balanced or invalid input, `2` usage error.

```
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar check "E = m * c^2" E=J m=kg c=m/s
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar check "d = g*t^3/2" d=m g=m/s^2 t=s --json
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar dimensions "m*v^2/2" m=kg v=m/s
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar groups rho=kg/m^3 v=m/s L=m mu=Pa*s
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar convert 100 degC K
java -jar target/buckingham-mcp-0.1.0-SNAPSHOT.jar units pressure
```

## Tools and resources

| tool | purpose |
|---|---|
| [`validate_equation_dimensions`](#tool-validate_equation_dimensions) | is one equation dimensionally consistent? |
| [`validate_equations`](#tool-validate_equations) | the same for a whole derivation in one call |
| [`get_expression_dimensions`](#tool-get_expression_dimensions) | dimensions of an expression, e.g. what a missing factor must have |
| [`find_dimensionless_groups`](#tool-find_dimensionless_groups) | Buckingham π groups of a set of variables |
| [`convert_units`](#tool-convert_units) | convert a value between units, including °C/°F |
| [`list_units`](#tool-list_units) | search the known units and constants |

All tools are advertised with `readOnlyHint`, `idempotentHint` and no `openWorldHint` (they only compute), so clients can run them without confirmation.
The server also exposes three MCP **resources** for clients that load context up front: `buckingham://syntax` (input syntax guide), `buckingham://units` and `buckingham://constants` (JSON catalogues).

## Tool: `validate_equation_dimensions`

**Input**
- `equation` (string): exactly one `=`, e.g. `"E = m * c^2"`. Operators `+ - * / ^` (or `**`), parentheses, unicode `²` `³`, functions (below), and [calculus and LaTeX notation](#calculus-and-latex). Each side is limited to 2000 characters.
- `variables` (object): maps every variable in the equation to a unit expression, e.g. `{"E": "J", "m": "kg", "c": "m/s"}`. Use `"1"` for dimensionless. Unit expressions can be compound (`kg*m^2/s^2`, `km/h`).

**Output** (also returned as `structuredContent`)

| field | meaning |
|---|---|
| `is_balanced` | both sides have the same dimensions |
| `status` | `ok` when the whole equation was analysed (balanced or not), otherwise the problem that stopped the analysis: `SYNTAX`, `UNKNOWN_VARIABLE`, `UNKNOWN_UNIT`, `INVALID_OPERATION`, `DIMENSION_MISMATCH` |
| `left_side_reduced`, `right_side_reduced` | SI base units, e.g. `kg*m^2/s^2` |
| `left_side_dimensions`, `right_side_dimensions` | e.g. `[M][L]^2[T]^-2` |
| `feedback` | targeted explanation, including which factor is missing on mismatch; dimensions carry their common name when they have one (`[M][L][T]^-2 (kg*m/s^2, force)`) |
| `suggestions` | optional, on a mismatch: concrete fixes (see below) |
| `warnings` | optional: unused variables, auto-filled constants, how the equation was interpreted (LaTeX, derivatives), unit-scale problems (see below) |

A mismatch is a normal result (`isError: false`). Malformed tool arguments are reported as tool errors (`isError: true`).

### Suggestions on a mismatch

When both sides are valid but differ, `suggestions` lists repairs that make the sides match by changing **one** thing:

```
d = 1/2*g*t^3     {d: m, g: m/s^2, t: s}
→ In the right side, change t^3 to t^2; both sides would then be [L].
E = m*c           {E: J, m: kg, c: m/s}
→ In the right side, change c to c^2; both sides would then be [M][L]^2[T]^-2.
F = m             {F: N, m: kg, a: m/s^2}
→ Multiply the right side by a, which is [L][T]^-2 (m/s^2, acceleration), if that quantity belongs in the formula.
```

- Exponent fixes are found for variables that are factors of a side (also in denominators, inside `sqrt` or in powers of products); variables inside sums or other functions are not touched, and a side that is a single variable is never rewritten.
- A declared variable that the right side does not use is proposed as a missing factor (or divisor) when its dimensions are exactly the missing ones.
- Hints are heuristics, not proofs: always check them against the physics. When no single change fixes the equation (for example `T = 2*pi*sqrt(g/L)`, where two variables are swapped) there are no suggestions.
- A sum of unlike terms (`DIMENSION_MISMATCH`) states the dimensions of the ratio of the two terms, which is the factor one of them is missing.

### Rules

- **Addition / subtraction** of unlike dimensions fails immediately (`DIMENSION_MISMATCH`). The constant `0` is compatible with any dimension, so `F - m*a = 0` and `max(x, 0)` are fine.
- **Transcendental functions** (`sin`, `cos`, `tan`, `asin`, …, `exp`, `ln`, `log`, `log10`, `log2`) need dimensionless arguments (`Arguments to trigonometric functions must be dimensionless or angles.`). Numbers, `pi`, `e`, `rad` and `sr` are dimensionless.
- **Angles and solid angles** collapse to 1 when multiplied with other units (`rad/s` is `1/s`, `cd*sr` is `cd`).
- **Exponents** on dimensioned quantities must be numeric constants; fractions such as `1/2` are exact. The exponent itself must be dimensionless.
- Other functions: `sqrt`, `cbrt`, `abs`, `min`, `max`, `hypot`, `atan2`, `pow`, `floor`, `ceil`, `round`, `sign`.

### Calculus and LaTeX

Derivatives, integrals and sums are checked dimensionally: `d/dt` divides by the dimensions of `t`, an integral multiplies by those of its variable.

| write | meaning | dimensions |
|---|---|---|
| `diff(x, t)`, `diff(x, t, 2)`, `dot(x)`, `ddot(x)` | derivative (`dot`/`ddot`: with respect to time) | `[x]/[t]^n` |
| `dv/dt`, `d^2x/dt^2`, `d2x/dt2`, `d²x/dt²`, `∂U/∂x`, `d(m*v)/dt` | Leibniz notation, rewritten to `diff(…)` | same |
| `integral(f, x)`, `integral(f, x, a, b)` | indefinite / definite integral | `[f][x]`; the bounds must have the dimensions of `x` (`0` and `inf` are always allowed) |
| `sum(f, i, a, b)` | sum over the dimensionless index `i` | `[f]`; the bounds must be dimensionless |

- Leibniz fractions are only recognised when the operand is a declared variable (or a parenthesised expression), so a declared `dv` or `dt` is never taken for a differential.
- An undeclared `dT`, `Delta_T`, `ΔT` or `\Delta T` takes the dimensions of `T` (with a warning) when `T` is declared.
- LaTeX (with or without `$…$`) is converted to the syntax above: `\frac`, `\sqrt[n]{}`, `^{}`, `_{}`, `\cdot`, `\times`, `\left`/`\right`, `\sin`, `\ln`, `\exp`, …, Greek letters, `\hbar`, `\infty`, `\partial`, `\Delta`, `\dot`/`\ddot`, `\vec`, `\mathrm`/`\text`, `\int_a^b f\,dx`, `\sum_{i=1}^{N}`, and relations (`\approx`, `\leq`, … are read as `=`). Unit strings may use LaTeX too (`\mathrm{kg}\,\mathrm{m}/\mathrm{s}^2`).
- Greek letters and subscripts are canonical: `\omega_{0}`, `ω_0` and `omega_0` are the same variable, in the equation and in `variables`.
- In LaTeX, juxtaposed letters such as `mv` are read as `m v` when every letter is a declared variable.
- Every rewritten equation is echoed in `warnings` (`Equation interpreted as: …`), and in syntax errors, so a misreading is easy to spot.
- Not supported (reported as `SYNTAX` errors): `\nabla`, `\hat`, `\prod`, `\lim`, `|x|`, contour/multiple integrals and function notation `f(x)` for declared quantities (write `f`).

### Unit scale warnings

Balance is decided on dimensions alone, but the declared units also have a size (`km` = 1000 m, `eV` = 1.6·10⁻¹⁹ J). When the dimensions match and the sizes do not, the result stays `is_balanced: true` and `warnings` carries entries starting with `Unit scale:`; the feedback then says so.

| situation | example |
|---|---|
| two terms of a sum (or arguments of `min`/`max`/`hypot`/`atan2`) in different units | `x = y + z` with `y` in km, `z` in m |
| the declared units make one side larger than the other and no numeric factor explains it | `KE = 1/2*m*v^2` with `KE` in kJ: a factor 1000 is missing |
| an integration bound in a different unit than the integration variable | `integral(F, x, 0, L)` with `x` in m and `L` in km |
| an argument of `sin`, `exp`, `ln`, … that is not a plain number or radian | `sin(theta)` with `theta` in degrees, `exp(-t/tau)` with `t` in ms and `tau` in s |

An explicit numeric factor is accepted: `d_km = d_m/1000`, `v_kmh = 3.6*v` and `E_eV = E_J/1.602176634e-19` give no warning. Only numeric literals and `pi`/`e` count as factors; a wrong factor (`d_km = d_m/100`) is reported.
Units with no single size (`ton`, `therm`, `mil`, `dB`) never trigger scale warnings. Scale warnings are about mixing units, not errors: with coherent SI units (m, kg, s, …) there are none.

### Units

- SI base and derived units with all SI prefixes (`k`, `m`, `µ`, … or names such as `kilo`), plus plural names (`meters`, `hours`).
- Common non-SI units: `eV`, `L`, `bar`, `mmHg`, `atm`, `psi`, `h`, `min`, `day`, `yr`, `Wh`, `ft`, `lb`, `hp`, `rpm`, CGS units, atomic/astronomical units (`a0`, `Ry`, `Eh`, `Msun`, `Jy`), information units (`bit`, `B`, `Mbps`), and aliases such as `gpm`, `sq_ft`, `inH2O`.
- Prefixes only apply to units that accept them: `keV`, `kWh`, `mbar` are valid; `kmin`, `kpsi` are not.

### Physical constants

These names may be left out of `variables`; a warning reports the assumed unit: `c_0`, `h_planck`, `hbar`, `k_B`, `N_A`, `R_gas`, `G_N`, `g_0`, `sigma_SB`, `epsilon_0`, `mu_0`, `e_charge`, `m_e`, `m_p`, `m_n`, `a_0`, `F_faraday`, `Z_0`, `alpha_fs`.
Single letters such as `c`, `h`, `k`, `G` are never auto-filled, and a declared variable always wins.

### Limitations

- Balance is decided on **dimensions**; unit sizes only produce the warnings described above. A factor hidden in a sum of differently scaled terms, or in a function, is not tracked, and then no scale warning is given.
- Dimensionally identical quantities are indistinguishable: `Hz` vs `rad/s`, `N*m` (torque) vs `J`, `Gy` vs `Sv`.
- Inside equations `°C` and `°F` are temperature differences (`K`), so `T_K - T_0` is fine but `T_K - 273.15` is a dimensional error; absolute offsets are only applied by `convert_units`.
- Units cannot be written inside the equation (`E = 5 J`); use a variable and declare its unit.

## Tool: `get_expression_dimensions`

Computes the dimensions of a single expression (no `=`): useful to find out what a missing factor, or a whole side of an equation, must have.

**Input**: `expression` (same syntax as equations: plain text, LaTeX, derivatives, integrals, sums) and `variables` (name → unit).
**Output**: `status` (`ok` or the same problem categories as above), `dimensions` (`[M][L]^2[T]^-2`), `si_units` (`kg*m^2/s^2`), `quantity` (common name such as `velocity` or `pressure, stress or energy density`, when there is one), `is_dimensionless`, `feedback`, optional `warnings`.

```
dimensions "sqrt(L/g)" L=m g=m/s^2     →  [T]  s
```

## Tool: `find_dimensionless_groups`

Applies the **Buckingham π theorem**: from variables and their units it returns a complete set of independent dimensionless groups, with exact (rational) exponents.

**Input**
- `variables` (object, required): name → unit, e.g. `{"rho": "kg/m^3", "v": "m/s", "L": "m", "mu": "Pa*s", "F": "N"}`. Order matters: earlier variables are preferred as repeating variables.
- `dependent_variable` (string, optional): the quantity to solve for. It is never a repeating variable, so it appears in exactly one group (the others are the independent parameters of the problem).
- `repeating_variables` (array, optional): explicit repeating variables; they must be independent and as many as the rank of the dimension matrix. Without them the first independent set (in the given order) with the fewest fractional exponents is used.

**Output**: `status`, `number_of_variables`, `rank`, `number_of_groups` (= variables − rank), `repeating_variables`, `groups` (`expression` such as `mu/(rho*v*L)` and `exponents` such as `{"mu": "1", "rho": "-1", …}`), `feedback`, optional `warnings`.

```
groups rho=kg/m^3 v=m/s L=m mu=Pa*s F=N --dependent F
→ mu/(rho*v*L)        (1/Reynolds number)
  F/(rho*v^2*L^2)     (Euler-like number)
```

Groups are not unique: any product of powers of the groups is again dimensionless, and other repeating variables give other sets. Only dimensions are used, so dimensionally identical quantities are not distinguished (for example two lengths give the group `L1/L2`, which is correct but only meaningful if you list both).

## Tool: `validate_equations`

Checks up to 100 equations in one call, for example every step of a derivation, so one round trip tells the LLM which step introduced the error.

**Input**: `equations` (array of `{"equation": "...", "variables": {...}}`) and optional shared `variables` (name → unit). A variable declared in an item overrides the shared one.
**Output**: `status`, `count`, `balanced_count`, `all_balanced`, `first_failure` (index of the first equation that is not balanced), `results` (one `{index, equation, result}` per equation, where `result` is exactly the payload of `validate_equation_dimensions`), `feedback`.
A malformed item (not an object, no `equation`) gets a `SYNTAX` result of its own and does not stop the others. A malformed list or more than 100 items is a tool error.

## Tool: `list_units`

Searches the unit symbols and physical constants the server understands, so an LLM does not have to guess spellings.

**Input** (all optional): `query` (text matched against unit names, constant names and descriptions, and quantity names such as `pressure`; an exact symbol such as `kPa` is always found), `dimension` (a unit expression such as `kg/(m*s^2)`: only entries with exactly those dimensions), `limit` (entries per list, default 40, at most 500).
**Output**: `status`, `units` (`name`, `dimensions`, `si_units`, `quantity`, `size_in_si`, `accepts_prefixes`, `note`), `constants` (`name`, `description`, `unit`, `dimensions`, `quantity`), `total_units`, `total_constants`, `feedback`.
The list holds the base names only: apply a prefix to those with `accepts_prefixes` (`kWh` is `k` + `Wh`).

```
units pressure                            →  Pa, bar, atm, mmHg, psi, Torr, …
units --dimension "kg*m^2/s^2" --limit 5  →  energy units: J, eV, cal, BTU, …
```

## Tool: `convert_units`

Converts a number between two units of the same dimensions, using the same unit syntax as `variables` (symbols, prefixes, products and quotients, LaTeX).

**Input**: `value` (number), `from` (unit), `to` (unit).
**Output**: `status`, `result`, `factor`, `offset` (only between temperature scales), `dimensions`, `si_units`, `feedback`, optional `warnings`. `result = value * factor + offset`.

```
convert 60 km/h m/s      →  16.6666666667 m/s
convert 100 degC K       →  373.15 K         (factor 1, offset 273.15)
convert 32 degF degC     →  0 degC
convert 1 m s            →  DIMENSION_MISMATCH
convert 1 ton kg         →  INVALID_OPERATION: a ton is 1000 kg (metric), 907.18 kg (short) or 1016.05 kg (long)
```

- `degC`, `°C`, `degF`, `°F` and `K` are converted as absolute temperatures when the whole string is one of them (the other side may also be a prefixed kelvin such as `mK`); inside compound units (`degC/m`) they are differences. The warning reminds you to use only the factor for a temperature difference.
- Units with no single size (`ton`, `therm`, `mil`, `dB`, `bel`) are refused with a hint to an unambiguous unit. US customary volumes are used (`gal` = 3.785411784 L), the `yr` is the Julian year and `hp` is the mechanical horsepower.
- Results are rounded to 12 significant digits.

## Development

```
mvn verify       # build, run the unit and protocol tests, build the shaded jar
docker build -t buckingham-mcp .
```

| class | role |
|---|---|
| `Parser`, `Node` | recursive-descent parser shared by equations and unit expressions (depth- and length-limited) |
| `Notation`, `Latex` | input normalisation: Greek/unicode to ASCII, Leibniz fractions, LaTeX to plain syntax |
| `Analyzer` | resolves the declared variables and produces the `ValidationResult` / `ExpressionResult` |
| `Quantities`, `Suggestions` | names of common dimensions; one-change repair hints for a mismatch |
| `Evaluator` | propagates `Dimension`s (and the size of the units, for scale warnings) through the tree |
| `UnitConverter` | `convert_units`: factors, offset temperature scales, ambiguous units |
| `DimensionlessGroups` | Buckingham π: exact rational rank/nullspace over the dimension matrix |
| `Dimension`, `Rational` | exponent vectors over the 7 SI base dimensions with exact fractions |
| `Units`, `Unit`, `Constants` | unit symbol registry (dimension and size in SI) and named physical constants |
| `Batch`, `Catalog` | `validate_equations` and `list_units` |
| `McpServer`, `ProtocolIo`, `Main` | SDK wiring; `ProtocolIo` answers malformed JSON-RPC lines and handles end of input, which the SDK's stdio transport does not |
| `Cli` | the `check`, `dimensions`, `groups`, `convert` and `units` commands |

## License

See [LICENSE](LICENSE).
