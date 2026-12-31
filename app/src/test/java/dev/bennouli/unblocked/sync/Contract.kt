package dev.bennouli.unblocked.sync

import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull

/** docs/openapi.json of the web repo, which the server is held to as well. */
object Contract {
    private val schemas = readResource("openapi.json").jsonObject
        .getValue("components").jsonObject.getValue("schemas").jsonObject

    fun readResource(name: String): JsonElement =
        Json.parseToJsonElement(assertNotNull(javaClass.getResource("/server/$name")).readText())

    /** Fails unless [json] is what the schema of that name says. */
    fun check(schema: String, json: String) {
        val problems = mutableListOf<String>()
        problems.check(schemas.getValue(schema).jsonObject, Json.parseToJsonElement(json), schema)
        assertEquals(emptyList(), problems.toList())
    }

    /** As much of JSON Schema as the file uses for what the app sends and receives. */
    private fun MutableList<String>.check(schema: JsonObject, value: JsonElement, at: String) {
        fun expect(isRight: Boolean, what: String) {
            if (!isRight) add("$at: $what")
        }
        schema["\$ref"]?.let { return check(schemas.getValue(it.jsonPrimitive.content.substringAfterLast('/')).jsonObject, value, at) }
        (schema["anyOf"] ?: schema["oneOf"])?.let { ways ->
            val fits = ways.jsonArray.count { mutableListOf<String>().apply { check(it.jsonObject, value, at) }.isEmpty() }
            return expect(fits > 0, "fits none of the ways")
        }
        schema["const"]?.let { expect(it == value, "is not $it") }
        fun limit(name: String) = schema[name]?.jsonPrimitive?.long
        when (schema["type"]?.jsonPrimitive?.content) {
            "null" -> expect(value == JsonNull, "is not null")
            "boolean" -> expect(value is JsonPrimitive && !value.isString && value.booleanOrNull != null, "is no boolean")
            "integer" -> {
                val number = (value as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
                expect(number != null, "is no integer")
                if (number != null) expect(number >= limit("minimum")!! && number <= limit("maximum")!!, "is out of range")
            }
            "string" -> {
                val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
                expect(text != null, "is no text")
                if (text == null) return
                schema["pattern"]?.let { expect(Regex(it.jsonPrimitive.content).containsMatchIn(text), "doesn't match") }
                limit("maxLength")?.let { expect(text.codePointCount(0, text.length) <= it, "is too long") }
            }
            "array" -> {
                expect(value is JsonArray, "is no list")
                if (value !is JsonArray) return
                limit("maxItems")?.let { expect(value.size <= it, "has too many") }
                if (schema["uniqueItems"] != null) expect(value.distinct().size == value.size, "has one twice")
                value.forEachIndexed { i, item -> check(schema.getValue("items").jsonObject, item, "$at[$i]") }
            }
            "object" -> {
                expect(value is JsonObject, "is no object")
                if (value !is JsonObject) return
                limit("maxProperties")?.let { expect(value.size <= it, "has too many") }
                schema["required"]?.jsonArray?.forEach { expect(it.jsonPrimitive.content in value, "lacks $it") }
                val properties = schema["properties"]?.jsonObject.orEmpty()
                for ((name, item) in value) {
                    schema["propertyNames"]?.let { check(it.jsonObject, JsonPrimitive(name), "$at, the name $name") }
                    val known = properties[name] ?: schema["additionalProperties"]
                    if (known is JsonObject) check(known, item, "$at.$name") else expect(known == null, "has the unknown $name")
                }
            }
        }
    }
}
