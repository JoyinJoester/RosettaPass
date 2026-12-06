# Material icons

The 35 Kotlin files in `app/src/main/java/takagi/ru/rosettapass/ui/icons/rounded`
are the extended icons actually used by RosettaPass, copied from
`androidx.compose.material:material-icons-extended-android:1.7.8` (sources JAR).
Only their package declaration was changed. Each file retains its Android Open
Source Project copyright and Apache 2.0 header; the license is in `LICENSE.txt`.

Basic icons and vector builder helpers still come from `material-icons-core`.
Do not restore the entire `material-icons-extended` dependency to add one icon:
copy the required vector source, retain its license header, and use the local
package. This keeps unminified debug APKs small without changing the artwork.
