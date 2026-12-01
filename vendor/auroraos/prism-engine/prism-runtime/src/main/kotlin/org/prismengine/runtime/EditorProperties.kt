// SPDX-License-Identifier: Apache-2.0
package org.prismengine.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.math.abs
import kotlin.math.round

@Serializable
enum class PropertyType { Number, Integer, Toggle, Color, Choice, Text }

@Serializable
data class PropertyDependency(val id: String, val equals: JsonPrimitive)

@Serializable
data class EditorProperty(
    val id: String, val label: String, val target: String, val type: PropertyType,
    val default: JsonPrimitive, val min: Double? = null, val max: Double? = null,
    val step: Double? = null, val options: List<JsonPrimitive> = emptyList(),
    val group: String? = null, val unit: String? = null, val dependsOn: PropertyDependency? = null,
) {
    internal fun validate(value: JsonPrimitive) {
        require(value !== JsonNull) { "$id cannot be null" }
        when (type) {
            PropertyType.Number, PropertyType.Integer -> {
                val number = value.doubleOrNull
                require(!value.isString && number != null && number.isFinite() &&
                    number >= requireNotNull(min) && number <= requireNotNull(max)) { "$id is outside its numeric range" }
                require(type != PropertyType.Integer || value.intOrNull != null) { "$id requires an integer" }
                val ticks = (number - min) / requireNotNull(step)
                require(abs(ticks - round(ticks)) <= 0.0001) { "$id does not match its declared step" }
            }
            PropertyType.Toggle -> require(!value.isString && value.booleanOrNull != null) { "$id requires a boolean" }
            PropertyType.Color -> {
                require(value.isString) { "$id requires a color string" }
                color(value.content)
            }
            PropertyType.Choice -> require(options.any { it.sameValue(value) }) { "$id requires a declared choice" }
            PropertyType.Text -> require(value.isString && value.content.length <= 120) { "$id requires short text" }
        }
    }
}

internal fun JsonPrimitive.sameValue(other: JsonPrimitive): Boolean =
    this == other || (!isString && !other.isString && doubleOrNull != null && doubleOrNull == other.doubleOrNull)

private val PROPERTY_ID = Regex("[a-z][a-z0-9_-]{0,63}")

internal fun validateProperties(properties: List<EditorProperty>, documents: Map<String, JsonObject>) {
    val index = properties.associateBy { it.id }
    require(properties.size <= 64 && index.size == properties.size &&
        properties.map { it.target }.distinct().size == properties.size) { "Duplicate or excessive property declarations" }
    for (property in properties) {
        require(PROPERTY_ID.matches(property.id) && property.label.length in 1..80)
        require((property.group?.length ?: 0) <= 80 && (property.unit?.length ?: 0) <= 16)
        val numeric = property.type == PropertyType.Number || property.type == PropertyType.Integer
        if (numeric) {
            val min = requireNotNull(property.min)
            val max = requireNotNull(property.max)
            val step = requireNotNull(property.step)
            require(min.isFinite() && max.isFinite() && step.isFinite() && min < max && step > 0 &&
                (max - min) / step in 1.0..2000.0)
            if (property.type == PropertyType.Integer) {
                require(min == round(min) && max == round(max) && step == round(step))
            }
        } else require(property.min == null && property.max == null && property.step == null)
        if (property.type == PropertyType.Choice) {
            require(property.options.size in 2..24 && property.options.distinct().size == property.options.size)
        } else require(property.options.isEmpty())
        val current = readTarget(documents, property.target)
        require(current.isString == property.default.isString && property.options.all { it.isString == current.isString })
        property.validate(current)
        property.validate(property.default)
        property.dependsOn?.let { dependency -> index.getValue(dependency.id).validate(dependency.equals) }
        val visited = mutableSetOf(property.id)
        var dependency = property.dependsOn
        while (dependency != null) {
            require(visited.add(dependency.id)) { "Cyclic property dependency" }
            dependency = index.getValue(dependency.id).dependsOn
        }
    }
}

/** Author bindings share the real document path. No duplicate preview or persistence state. */
private fun targetParts(target: String): List<String> {
    val parts = target.split('.')
    require(parts.size in 2..9 && parts.all { it.isNotBlank() } && parts.first() in EDITABLE_DOCUMENTS) {
        "Invalid property target $target"
    }
    return parts
}

internal val EDITABLE_DOCUMENTS = setOf("archetype", "motion", "tokens")

internal fun readTarget(documents: Map<String, JsonObject>, target: String): JsonPrimitive {
    val parts = targetParts(target)
    var value: JsonElement = documents.getValue(parts.first())
    for (part in parts.drop(1)) value = when (value) {
        is JsonObject -> value.getValue(part)
        is JsonArray -> value[part.toInt()]
        else -> error("Invalid property target $target")
    }
    require(value is JsonPrimitive && value !== JsonNull) { "Non-scalar property target $target" }
    return value
}

internal fun writeTarget(
    documents: Map<String, JsonObject>, target: String, value: JsonPrimitive,
): Map<String, JsonObject> {
    val path = targetParts(target)
    fun update(tree: JsonElement, index: Int): JsonElement {
        if (index == path.size) return value
        val child = path[index]
        return when (tree) {
            is JsonObject -> JsonObject(tree + (child to update(tree.getValue(child), index + 1)))
            is JsonArray -> JsonArray(tree.toMutableList().apply {
                val item = child.toInt()
                set(item, update(get(item), index + 1))
            })
            else -> error("Invalid property target $target")
        }
    }
    val root = path.first()
    return documents + (root to update(documents.getValue(root), 1).jsonObject)
}
