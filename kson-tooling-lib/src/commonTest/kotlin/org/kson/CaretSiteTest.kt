package org.kson

import org.kson.parser.Coordinates
import org.kson.parser.Location
import org.kson.value.navigation.json_pointer.JsonPointer
import org.kson.tooling.KsonTooling.parse
import org.kson.tooling.navigation.CaretSite
import kotlin.test.*

/**
 * Tests for [CaretSite]
 */
class CaretSiteTest {

    /**
     * Returns the [CaretSite] at the <caret> position in [documentWithCaret], which contains exactly one <caret> marker
     */
    private fun caretSiteIn(documentWithCaret: String): CaretSite? {
        val caretMarker = "<caret>"
        val caretIndex = documentWithCaret.indexOf(caretMarker)
        require(caretIndex >= 0) { "Document must contain $caretMarker marker" }

        // Calculate line and column
        val beforeCaret = documentWithCaret.take(caretIndex)
        val line = beforeCaret.count { it == '\n' }
        val column = caretIndex - (beforeCaret.lastIndexOf('\n') + 1)

        // Remove caret marker from document
        val document = documentWithCaret.replace(caretMarker, "")

        return CaretSite.at(parse(document), Coordinates(line, column))
    }

    private fun assertValuePointerAtCaret(
        documentWithCaret: String,
        expectedPath: JsonPointer?,
    ) {
        assertEquals(
            expectedPath,
            caretSiteIn(documentWithCaret)?.valuePointer?.pointer,
            "Value pointer's path does not match expected value"
        )
    }

    private fun assertSlotPointerAtCaret(
        documentWithCaret: String,
        expectedPath: JsonPointer?,
    ) {
        assertEquals(
            expectedPath,
            caretSiteIn(documentWithCaret)?.slot?.pointer?.pointer,
            "Slot pointer's path does not match expected value"
        )
    }

    @Test
    fun testValuePointer_simpleProperty() {
        assertValuePointerAtCaret(
            """
            name: <caret>John
            age: 30
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("name"))
        )
    }

    @Test
    fun testValuePointer_secondProperty() {
        assertValuePointerAtCaret(
            """
            name: John
            age: <caret>30
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("age"))
        )
    }

    @Test
    fun testValuePointer_nestedProperty() {
        assertValuePointerAtCaret(
            """
            person:
              name: <caret>Alice
              age: 25
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("person", "name"))
        )
    }

    @Test
    fun testValuePointer_deeplyNestedProperty() {
        assertValuePointerAtCaret(
            """
            company:
              address:
                city: <caret>Boston
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("company", "address", "city"))
        )
    }

    @Test
    fun testValuePointer_arrayItem() {
        assertValuePointerAtCaret(
            """
            tags:
              - <caret>kotlin
              - multiplatform
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("tags", "0")) // Path includes array index
        )
    }

    @Test
    fun testSlotPointer_freshDashListItem() {
        // a dash with no value yet opens the list's next item, so the caret targets that index
        assertSlotPointerAtCaret(
            """
            tags:
              - kotlin
              - <caret>
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("tags", "1"))
        )
    }

    @Test
    fun testSlotPointer_keyBeingTypedInPlainObject() {
        // the colon-less key lands in trailing content, so the path comes from `John` instead
        assertSlotPointerAtCaret(
            """
            person:
              name: John
              a<caret>
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("person"))
        )
    }

    @Test
    fun testSlotPointer_keyBeingTypedAfterList() {
        // a key can only belong to an object, so the path walks back out of the list above it
        assertSlotPointerAtCaret(
            """
            person:
              hobbies:
                - reading
              a<caret>
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("person"))
        )
    }

    @Test
    fun testSlotPointer_keyBeingTypedAfterDelimitedObject() {
        // the `}` ends `inner`, so the key belongs to the object around it, even though the last
        // value in `inner` ends right where the `}` begins
        assertSlotPointerAtCaret(
            """
            outer:
              inner: {x: y}
              a<caret>
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
    }

    @Test
    fun testSlotPointer_afterDelimitedListItem() {
        // a closed item leaves the caret in the list, just as `- y` would
        assertSlotPointerAtCaret(
            """
            items:
              - {x: y}
            <caret>
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("items"))
        )
    }

    @Test
    fun testSlotPointer_afterBracketList() {
        // the `]` ends `a`, so the caret is back in the root object, even though `2` ends right
        // where the `]` begins
        assertSlotPointerAtCaret(
            """
            a: [1, 2]
            <caret>
            """.trimIndent(),
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testSlotPointer_afterDelimitedDashList() {
        // likewise the `>` ends `a`, even though `y` ends right where the `>` begins
        assertSlotPointerAtCaret(
            """
            a: <- x - y>
            <caret>
            """.trimIndent(),
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testSlotPointer_afterEndDashedList() {
        // likewise the end-dash ends `a`, even though `y` ends right where the `=` begins
        assertSlotPointerAtCaret(
            """
            a:
              - x
              - y=
            <caret>
            """.trimIndent(),
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testSlotPointer_afterIgnoredEndDot() {
        // an end-dot inside `{}` is ignored, so it ends nothing and the caret is still in `settings`
        assertSlotPointerAtCaret(
            "settings: {theme: dark. <caret> }",
            expectedPath = JsonPointer.fromTokens(listOf("settings"))
        )
    }

    @Test
    fun testSlotPointer_afterEmptyValueCloser() {
        // past the `}` of `{a: }` the caret is in the object around it, not in the empty value of `a`
        assertSlotPointerAtCaret(
            "{x: {a: } <caret> }",
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testSlotPointer_afterEmptyValueCloserAndComma_forCompletion() {
        // past the comma after the `}` of an object with an empty value, the caret is in the container around it
        assertSlotPointerAtCaret(
            "{\"outer\": {\"x\": },\n<caret>\n}",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "{\"outer\": {\"x\": },<caret> \"b\": 2}",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "{\"list\": [{\"k\": },<caret> {}]}",
            expectedPath = JsonPointer.fromTokens(listOf("list"))
        )
    }

    @Test
    fun testValuePointer_afterEmptyValueCloserAndComma_forDefinition() {
        // a definition lookup describes the token at the caret, and whitespace past a comma is on none
        assertValuePointerAtCaret(
            "{\"outer\": {\"x\": },\n<caret>\n}",
            expectedPath = null
        )
    }

    @Test
    fun testSlotPointer_afterQuotedValueAndComma_forCompletion() {
        // a quoted string's span ends before its close quote, so the comma starts outside it; the caret past the
        // comma is still in `outer`, as it is after an unquoted value
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": \"x\",\n<caret>\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": 1,\n<caret>\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
    }

    @Test
    fun testValuePointer_afterQuotedValueAndComma_forDefinition() {
        // whitespace past a comma is on no token, whatever the value before it
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": \"x\",\n<caret>\n}}",
            expectedPath = null
        )
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": 1,\n<caret>\n}}",
            expectedPath = null
        )
    }

    @Test
    fun testSlotPointer_afterQuotedListItemAndComma() {
        // likewise the caret past `"red",` is still in the list
        assertSlotPointerAtCaret(
            "{\"tags\": [\"red\",\n<caret>\n]}",
            expectedPath = JsonPointer.fromTokens(listOf("tags"))
        )
    }

    @Test
    fun testSlotPointer_rightAfterComma_forCompletion() {
        // the caret touching the comma's end is past the comma, in `outer`
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": 1,<caret>\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": \"x\",<caret>\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
    }

    @Test
    fun testValuePointer_rightAfterComma_forDefinition() {
        // a comma is neither a key nor a value, so a caret at the end of the comma is on no token
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": 1,<caret>\n}}",
            expectedPath = null
        )
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": \"x\",<caret>\n}}",
            expectedPath = null
        )
    }

    @Test
    fun testSlotPointer_beforeComma_forCompletion() {
        // the caret touching the value is still on it, as at `a: tr<caret>` without a comma
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": tr<caret>,\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer", "a"))
        )
    }

    @Test
    fun testSlotPointer_betweenQuotedValueAndComma_forCompletion() {
        // likewise the caret touching the close quote is on the value, as at `"a": "x"<caret>` without a comma
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": \"x\"<caret>,\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer", "a"))
        )
    }

    @Test
    fun testValuePointer_betweenQuotedValueAndComma_forDefinition() {
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": \"x\"<caret>,\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer", "a"))
        )
        assertValuePointerAtCaret(
            "outer:\n  a: 'x'<caret>,\n  b: 1",
            expectedPath = JsonPointer.fromTokens(listOf("outer", "a"))
        )
    }

    @Test
    fun testValueAndSlot_betweenQuotedListItemAndComma() {
        assertSlotPointerAtCaret(
            "{\"tags\": [\"red\"<caret>, \"blue\"]}",
            expectedPath = JsonPointer.fromTokens(listOf("tags", "0"))
        )
        assertValuePointerAtCaret(
            "{\"tags\": [\"red\"<caret>, \"blue\"]}",
            expectedPath = JsonPointer.fromTokens(listOf("tags", "0"))
        )
    }

    @Test
    fun testSlotPointer_betweenCloserAndComma_forCompletion() {
        // a closer ends a value, so a caret at the end of the closer is past the value, in the object around the value
        assertSlotPointerAtCaret(
            "{\"outer\": {\"x\": 1}<caret>, \"b\": 2}",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "{\"outer\": [1, 2]<caret>, \"b\": 2}",
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testValuePointer_betweenCloserAndComma_forDefinition() {
        // a caret touching the `}` is past it, as whitespace past the `}` is, so on no token
        assertValuePointerAtCaret(
            "{\"outer\": {\"x\": 1}<caret>, \"b\": 2}",
            expectedPath = null
        )
        assertValuePointerAtCaret(
            "{\"outer\": {\"x\": 1} <caret>, \"b\": 2}",
            expectedPath = null
        )
    }

    @Test
    fun testSlotPointer_touchingCloserWithoutComma() {
        assertSlotPointerAtCaret(
            "{\"outer\": {\"x\": 1}<caret>\n}",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "a: [1, 2]<caret>\nb: 3",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "a: <- x - y><caret>\nb: 3",
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testSlotPointer_touchingEmptyValueCloser() {
        // touching the `}` of `{a: }` is past it, in the object around it, not in the empty value of `a`
        assertSlotPointerAtCaret(
            "{x: {a: }<caret> }",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "{\"outer\": {\"x\": }<caret>, \"b\": 2}",
            expectedPath = JsonPointer.ROOT
        )
    }

    @Test
    fun testSlotPointer_touchingEndDotOrEndDash() {
        assertSlotPointerAtCaret(
            "a:\n  x: y.<caret>\nb: 3",
            expectedPath = JsonPointer.ROOT
        )
        assertSlotPointerAtCaret(
            "a:\n  - x\n  - y=<caret>\nb: 3",
            expectedPath = JsonPointer.ROOT
        )
        // an end-dot inside `{}` ends nothing, so past it the caret is still in `settings`
        assertSlotPointerAtCaret(
            "settings: {theme: dark.<caret> }",
            expectedPath = JsonPointer.fromTokens(listOf("settings"))
        )
    }

    @Test
    fun testValuePointer_beforeSpacedComma_forDefinition() {
        // whitespace before a comma is on no token, as whitespace past one is
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": 1 <caret>,\n}}",
            expectedPath = null
        )
        assertValuePointerAtCaret(
            "{\"outer\": {\"a\": \"x\" <caret>,\n}}",
            expectedPath = null
        )
    }

    @Test
    fun testSlotPointer_afterValueSpacedFromItsComma() {
        assertSlotPointerAtCaret(
            "{\"outer\": {\"a\": 1 ,\n<caret>\n}}",
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
    }

    @Test
    fun testSlotPointer_afterCommaBetweenDashListsInBrackets_forCompletion() {
        // `[- 1, - 2]` is a bracket list of two dash lists.  Past the comma the caret is in the bracket list, not in
        // the first dash list
        assertSlotPointerAtCaret(
            "{outer: [- 1,<caret> - 2]}",
            expectedPath = JsonPointer.fromTokens(listOf("outer"))
        )
    }

    @Test
    fun testSlotPointer_afterCommaOutsideTree_forCompletion() {
        // a comma after an undelimited object is trailing content outside the tree, so the caret is resolved from the
        // token before the comma
        assertSlotPointerAtCaret(
            "a:\n  b: 1,\n  <caret>",
            expectedPath = JsonPointer.fromTokens(listOf("a"))
        )
    }

    @Test
    fun testSlotPointer_afterCommaBeforeFurtherComma_forCompletion() {
        // extra commas directly after the comma form an error element, so the error element is the node at the
        // comma's end
        assertSlotPointerAtCaret(
            "{x: [1,<caret>,, 2]}",
            expectedPath = JsonPointer.fromTokens(listOf("x", "1"))
        )
    }

    @Test
    fun testSlotPointer_betweenValueAndCloser_forCompletion() {
        // the caret is at the `}`, not past it, so it is still on `act`
        assertSlotPointerAtCaret(
            "{status: act<caret>}",
            expectedPath = JsonPointer.fromTokens(listOf("status"))
        )
    }

    @Test
    fun testValuePointer_betweenValueAndCloser_forDefinition() {
        assertValuePointerAtCaret(
            "{status: act<caret>}",
            expectedPath = JsonPointer.fromTokens(listOf("status"))
        )
    }

    @Test
    fun testValueAndSlot_betweenColonAndCloser() {
        // the caret touching the `}` right after a colon is in that empty value, at any depth
        assertSlotPointerAtCaret(
            "{a: <caret>}",
            expectedPath = JsonPointer.fromTokens(listOf("a"))
        )
        assertValuePointerAtCaret(
            "{a: <caret>}",
            expectedPath = JsonPointer.fromTokens(listOf("a"))
        )
        assertSlotPointerAtCaret(
            "{x: {a: <caret>}}",
            expectedPath = JsonPointer.fromTokens(listOf("x", "a"))
        )
        assertValuePointerAtCaret(
            "{x: {a: <caret>}}",
            expectedPath = JsonPointer.fromTokens(listOf("x", "a"))
        )
    }

    @Test
    fun testValueAndSlot_betweenColonAndQuotedValue() {
        // the caret just before a value's open quote is in that value
        assertSlotPointerAtCaret(
            "{\"a\": <caret>\"x\"}",
            expectedPath = JsonPointer.fromTokens(listOf("a"))
        )
        assertValuePointerAtCaret(
            "{\"a\": <caret>\"x\"}",
            expectedPath = JsonPointer.fromTokens(listOf("a"))
        )
    }

    @Test
    fun testValueAndSlot_betweenColonAndUnreadableValue() {
        // the caret before a value the parser cannot read, here a list without dashes, is still on its property
        assertSlotPointerAtCaret(
            "{x: <caret><1>}",
            expectedPath = JsonPointer.fromTokens(listOf("x"))
        )
        assertValuePointerAtCaret(
            "{x: <caret><1>}",
            expectedPath = JsonPointer.fromTokens(listOf("x"))
        )
    }

    @Test
    fun testSlotPointer_betweenColonAndComma() {
        // a comma is not part of a value, so a caret before the comma is still right after the colon
        assertSlotPointerAtCaret(
            "{a: <caret>,}",
            expectedPath = JsonPointer.fromTokens(listOf("a"))
        )
    }

    @Test
    fun testValuePointer_definitionAfterDelimitedObject() {
        // whitespace past the `}` is on no token, so it resolves to neither the object nor `dark` inside it
        assertValuePointerAtCaret(
            "settings: {theme: dark} <caret>",
            expectedPath = null
        )
    }

    @Test
    fun testValuePointer_definitionAfterBracketList() {
        assertValuePointerAtCaret(
            "a: [1, 2] <caret>",
            expectedPath = null
        )
    }

    @Test
    fun testValuePointer_definitionOffAToken() {
        // a definition lookup describes the token at the caret, and a comment, the space after a colon or an empty
        // document holds none
        assertValuePointerAtCaret("a: x # a <caret>note\nb: y", expectedPath = null)
        assertValuePointerAtCaret("# a <caret>note\na: x", expectedPath = null)
        assertValuePointerAtCaret("name: <caret>\nage: 30", expectedPath = null)
        assertValuePointerAtCaret("<caret>", expectedPath = null)
    }

    @Test
    fun testValuePointer_definitionAtKeyBeingTyped() {
        // only completion knows the caret is mid-keystroke: a definition lookup on content the
        // parser dropped resolves nothing rather than guessing from a token elsewhere
        assertValuePointerAtCaret(
            """
            person:
              name: John
              a<caret>
            """.trimIndent(),
            expectedPath = null
        )
    }

    @Test
    fun testValuePointer_nestedArrayItem() {
        assertValuePointerAtCaret(
            """
            users:
              - name: <caret>Alice
                age: 30
              - name: Bob
                age: 25
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("users", "0", "name")) // Path includes array index and property name
        )
    }

    @Test
    fun testSlotPointer_afterColon() {
        assertSlotPointerAtCaret(
            """
            name: <caret>
            age: 30
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("name"))
        )
    }

    @Test
    fun testSlotPointer_emptyDocument() {
        assertSlotPointerAtCaret(
            "<caret>",
            expectedPath = JsonPointer.ROOT // Empty document returns root pointer for schema completions
        )
    }

    @Test
    fun testValuePointer_rootLevel() {
        // When caret is at the start of a line with a property, it returns that property's path
        assertValuePointerAtCaret(
            """
            <caret>name: John
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("name"))
        )
    }


    @Test
    fun testValuePointer_classic_simpleProperty() {
        assertValuePointerAtCaret(
            """
            {
              "name": "<caret>John",
              "age": 30
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("name"))
        )
    }

    @Test
    fun testValuePointer_classic_secondProperty() {
        assertValuePointerAtCaret(
            """
            {
              "name": "John",
              "age": <caret>30
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("age"))
        )
    }

    @Test
    fun testValuePointer_classic_nestedProperty() {
        assertValuePointerAtCaret(
            """
            {
              "person": {
                "name": "<caret>Alice",
                "age": 25
              }
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("person", "name"))
        )
    }

    @Test
    fun testValuePointer_classic_deeplyNestedProperty() {
        assertValuePointerAtCaret(
            """
            {
              "company": {
                "address": {
                  "city": "<caret>Boston"
                }
              }
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("company", "address", "city"))
        )
    }

    @Test
    fun testValuePointer_classic_arrayItem() {
        assertValuePointerAtCaret(
            """
            {
              "tags": [
                "<caret>kotlin",
                "multiplatform"
              ]
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("tags", "0")) // Path includes array index
        )
    }

    @Test
    fun testValuePointer_classic_nestedArrayItem() {
        assertValuePointerAtCaret(
            """
            {
              "users": [
                {
                  "name": "<caret>Alice",
                  "age": 30
                },
                {
                  "name": "Bob",
                  "age": 25
                }
              ]
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("users", "0", "name")) // Path includes array index and property name
        )
    }

    @Test
    fun testSlotPointer_classic_afterColon() {
        assertSlotPointerAtCaret(
            """
            {
              "name": <caret>,
              "age": 30
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("name"))
        )
    }

    @Test
    fun testSlotPointer_classic_emptyDocument() {
        assertSlotPointerAtCaret(
            "<caret>",
            expectedPath = JsonPointer.ROOT // Empty document returns root pointer for schema completions
        )
    }

    @Test
    fun testValuePointer_classic_rootLevel() {
        assertValuePointerAtCaret(
            """
            {<caret>
              "name": "John"
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(emptyList()) // At root level inside braces
        )
    }

    @Test
    fun testValuePointer_classic_multiLevelNesting() {
        assertValuePointerAtCaret(
            """
            {
              "root": {
                "level1": {
                  "level2": {
                    "level<caret>3": "value"
                  }
                }
              }
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("root", "level1", "level2", "level3"))
        )
    }

    @Test
    fun testSlotPointer_classic_fixInvalidDocumentWithoutKey() {
        assertSlotPointerAtCaret(
            """
            {
              "key": <caret>
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("key"))
        )
    }

    @Test
    fun testSlotPointer_classic_onPropertyKey_forCompletion() {
        // When cursor is on property key, for completion, path should drop last element (go to parent)
        assertSlotPointerAtCaret(
            """
            {
              "user<caret>name": "johndoe"
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(emptyList()) // Drops "username", returns empty (parent of root)
        )
    }

    @Test
    fun testValuePointer_classic_onPropertyKey_forDefinition() {
        // When cursor is on property key, for definition, path should keep the property
        assertValuePointerAtCaret(
            """
            {
              "user<caret>name": "johndoe"
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("username")) // Keeps "username" for definition lookup
        )
    }

    @Test
    fun testSlotPointer_classic_repeatedPropertyName_afterColon() {
        // When a property name appears at multiple nesting levels, the path builder
        // should still correctly add the inner property name after its colon.
        // Regression test: previously the string comparison guard against duplicate
        // pointer tokens would false-negative when the same name appeared at both levels.
        assertSlotPointerAtCaret(
            """
            {
              "name": {
                "name": <caret>
              }
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("name", "name"))
        )
    }

    @Test
    fun testSlotPointer_classic_escapedPropertyKey_afterColon() {
        // Property key with escape sequences — the path should use the processed
        // (unescaped) key, matching what the AST walker produces.
        assertSlotPointerAtCaret(
            """
            {
              "key\twith\ttabs": <caret>
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("key\twith\ttabs"))
        )
    }

    @Test
    fun testValuePointer_classic_escapedPropertyKey_onKey() {
        // Cursor on a quoted key with escapes — definition lookup should use processed name
        assertValuePointerAtCaret(
            """
            {
              "key<caret>\twith\ttabs": "value"
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("key\twith\ttabs"))
        )
    }

    @Test
    fun testSlotPointer_classic_quoteEscapedPropertyKey_afterColon() {
        // A key may only escape the quote that delimits it, so `\'` is processed in the single-quoted
        // key but kept as an invalid escape in the double-quoted one
        assertSlotPointerAtCaret(
            """
            {
              'it\'s': {
                "it\'s": <caret>
              }
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("it's", "it\\'s"))
        )
    }

    @Test
    fun testValuePointer_classic_quoteEscapedPropertyKey_onKey() {
        // Cursor on a double-quoted key with an invalid `\'` escape does not process the invalid escape
        assertValuePointerAtCaret(
            """
            {
              "it<caret>\'s": "value"
            }
            """.trimIndent(),
            expectedPath = JsonPointer.fromTokens(listOf("it\\'s"))
        )
    }

    /**
     * Helper to test the slot's placeholder span ([CaretSite.Placeholder.location]) at the
     * <caret> position.
     *
     * [expectedPlaceholderText], when non-null, is the exact source substring the placeholder must
     * span; a placeholder is the value the caret is authoring, so the occurrence looked for is the
     * one nearest before the caret. Pass null to assert the caret contributes no placeholder.
     */
    private fun assertPlaceholderAtCaret(
        documentWithCaret: String,
        expectedPlaceholderText: String?
    ) {
        val caretMarker = "<caret>"
        val caretIndex = documentWithCaret.indexOf(caretMarker)
        require(caretIndex >= 0) { "Document must contain $caretMarker marker" }

        // Calculate line and column
        val beforeCaret = documentWithCaret.take(caretIndex)
        val line = beforeCaret.count { it == '\n' }
        val column = caretIndex - (beforeCaret.lastIndexOf('\n') + 1)

        // Remove caret marker from document
        val document = documentWithCaret.replace(caretMarker, "")

        val slot = CaretSite.at(parse(document), Coordinates(line, column))?.slot
        val placeholder = slot?.placeholder?.location

        val expected = expectedPlaceholderText?.let { text ->
            val start = document.lastIndexOf(text, caretIndex)
            require(start >= 0) { "Expected placeholder text not found before the caret: \"$text\"" }
            locationOf(document, start, start + text.length)
        }

        assertEquals(expected, placeholder, "Placeholder span does not match expected value")
    }

    /** Builds the [Location] covering the half-open offset range [[startOffset], [endOffset]) in [document]. */
    private fun locationOf(document: String, startOffset: Int, endOffset: Int): Location {
        fun coordinatesAt(offset: Int): Coordinates {
            val prefix = document.take(offset)
            return Coordinates(prefix.count { it == '\n' }, offset - (prefix.lastIndexOf('\n') + 1))
        }
        return Location(coordinatesAt(startOffset), coordinatesAt(endOffset), startOffset, endOffset)
    }

    @Test
    fun testPlaceholder_scalarCaretInside() {
        // The caret sits inside a scalar value, so that scalar's own span is the placeholder.
        assertPlaceholderAtCaret(
            """
            name: Jo<caret>hn
            age: 30
            """.trimIndent(),
            expectedPlaceholderText = "John"
        )
    }

    @Test
    fun testPlaceholder_quotedScalarExcludesQuotes() {
        // For a quoted string the placeholder spans the content, not the surrounding quotes.
        assertPlaceholderAtCaret(
            """
            name: "Jo<caret>hn"
            """.trimIndent(),
            expectedPlaceholderText = "John"
        )
    }

    @Test
    fun testPlaceholder_scalarCaretAtCloser() {
        // A caret at the `}` that ends a scalar, not past it, is still authoring that scalar.
        assertPlaceholderAtCaret(
            "{status: act<caret>}",
            expectedPlaceholderText = "act"
        )
    }

    @Test
    fun testPlaceholder_freshDashListItem() {
        assertPlaceholderAtCaret(
            """
            items:
              - <caret>
            """.trimIndent(),
            expectedPlaceholderText = "- "
        )
    }

    @Test
    fun testPlaceholder_freshDashListItemAfterCommittedItem() {
        assertPlaceholderAtCaret(
            """
            items:
              - one
              - <caret>
            """.trimIndent(),
            expectedPlaceholderText = "- "
        )
    }

    @Test
    fun testPlaceholder_insideListLiteralIsNull() {
        // A list literal is a committed structural choice whose own type must still narrow, so it
        // contributes no placeholder.
        assertPlaceholderAtCaret(
            """
            value: [<caret>]
            """.trimIndent(),
            expectedPlaceholderText = null
        )
    }

    @Test
    fun testPlaceholder_onListLiteralIsNull() {
        // Same when the caret is on the list literal's opening bracket rather than inside it.
        assertPlaceholderAtCaret(
            """
            value: <caret>[]
            """.trimIndent(),
            expectedPlaceholderText = null
        )
    }

    @Test
    fun testPlaceholder_propertyNameLineIsNull() {
        // A fresh property-name line follows a committed sibling's last token (not a dash), so there
        // is no placeholder and the committed sibling still narrows.
        assertPlaceholderAtCaret(
            """
            name: John
            <caret>
            """.trimIndent(),
            expectedPlaceholderText = null
        )
    }
}
