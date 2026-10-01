# buckingham-mcp: input syntax

## Equations and expressions

- Operators: `+ - * / ^` (also `**`), parentheses. `=` separates the sides of an equation (`≈ ≤ ≥ < >` and LaTeX `\approx`, `\leq`, … are read as `=`).
- Numbers (`0.5`, `1e-3`), `pi` and `e` are dimensionless. The constant `0` is compatible with every dimension.
- Functions: `sin cos tan asin acos atan sinh cosh tanh exp ln log log10 log2 sqrt cbrt abs min max hypot atan2 pow floor ceil round sign`.
  Arguments of trigonometric, exponential and logarithmic functions must be dimensionless.
- Exponents on dimensioned quantities must be numeric constants (`t^2`, `x^(1/2)`).
- Units cannot be written inside the equation: declare each variable in `variables` with its unit (`{"E": "J", "m": "kg"}`; `"1"` for dimensionless).

## Calculus and sums

| write | meaning |
|---|---|
| `diff(x, t)`, `diff(x, t, 2)`, `dv/dt`, `d^2x/dt^2`, `∂U/∂x`, `dot(x)`, `ddot(x)` | derivatives |
| `integral(f, x)`, `integral(f, x, a, b)`, `\int_a^b f\,dx` | integrals (bounds have the dimensions of `x`; `0` and `inf` always allowed) |
| `sum(f, i, a, b)`, `\sum_{i=1}^{N} f` | sums over a dimensionless index |

## LaTeX and Unicode

`\frac`, `\sqrt`, `^{}`, `_{}`, `\cdot`, `\times`, `\left`/`\right`, Greek letters (`\omega`, `ω`, `omega` are the same variable), `\hbar`, `\partial`, `\Delta`, `\dot`, `\mathrm`, … are converted before analysis.
Every rewritten equation is echoed in `warnings` as `Equation interpreted as: …`.

## Units

SI base and derived units with all prefixes (`kPa`, `mm`, `µs`, `GeV`), plus `eV L bar atm mmHg psi h min day yr Wh ft lb hp rpm` and many more. Use the `list_units` tool to search them.
Unit expressions combine symbols with `* / ^ ( )`: `kg*m^2/s^2`, `W/(m^2*K^4)`, `\mathrm{kg}\,\mathrm{m}/\mathrm{s}^2`.
`degC` and `degF` are temperature differences inside equations; `convert_units` applies the offsets.

## Constants

These names need no entry in `variables` (a warning reports the assumed unit): `c_0 h_planck hbar k_B N_A R_gas G_N g_0 sigma_SB epsilon_0 mu_0 e_charge m_e m_p m_n a_0 F_faraday Z_0 alpha_fs`.
Single letters such as `c`, `h`, `k`, `G` are never auto-filled.

## Results

- `status` is `ok` when the analysis completed (even if the sides differ); otherwise `SYNTAX`, `UNKNOWN_VARIABLE`, `UNKNOWN_UNIT`, `INVALID_OPERATION` or `DIMENSION_MISMATCH`.
- `is_balanced: false` comes with `suggestions` (an exponent to change, a variable to multiply by).
- `warnings` starting with `Unit scale:` report mixed units of the same dimension (km with m, degrees in `sin`) that a pure dimension check cannot see.
