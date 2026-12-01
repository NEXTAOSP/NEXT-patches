// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.json.*
import kotlinx.serialization.serializer

/** Kotlin JSON accepts quoted numerics even in strict mode. Pack v1 requires the JSON types themselves. */
internal inline fun <reified T> Json.decodeStrict(element: JsonElement): T {
    val serializer = serializer<T>()
    requireJsonType(serializer.descriptor, element)
    return decodeFromJsonElement(serializer, element)
}

@OptIn(ExperimentalSerializationApi::class)
internal fun requireJsonType(descriptor: SerialDescriptor, value: JsonElement) {
    if (value === JsonNull && descriptor.isNullable) return
    val name = descriptor.serialName.removeSuffix("?")
    if (name == "kotlinx.serialization.json.JsonPrimitive") {
        require(value is JsonPrimitive && value !== JsonNull)
        return
    }
    when (descriptor.kind) {
        StructureKind.CLASS, StructureKind.OBJECT -> {
            require(value is JsonObject) { "Expected an object for $name" }
            for ((key, field) in value) {
                val index = descriptor.getElementIndex(key)
                require(index >= 0) { "Unknown property $key in $name" }
                requireJsonType(descriptor.getElementDescriptor(index), field)
            }
        }
        StructureKind.LIST -> {
            require(value is JsonArray) { "Expected an array for $name" }
            for (field in value) requireJsonType(descriptor.getElementDescriptor(0), field)
        }
        StructureKind.MAP -> {
            require(value is JsonObject) { "Expected an object for $name" }
            for (field in value.values) requireJsonType(descriptor.getElementDescriptor(1), field)
        }
        PrimitiveKind.STRING, PrimitiveKind.CHAR, SerialKind.ENUM ->
            require(value is JsonPrimitive && value.isString) { "Expected a string for $name" }
        PrimitiveKind.BOOLEAN ->
            require(value is JsonPrimitive && !value.isString && value.booleanOrNull != null) { "Expected a boolean for $name" }
        is PrimitiveKind ->
            require(value is JsonPrimitive && !value.isString && value.doubleOrNull != null) { "Expected a number for $name" }
        else -> error("Unsupported pack field $name")
    }
}
