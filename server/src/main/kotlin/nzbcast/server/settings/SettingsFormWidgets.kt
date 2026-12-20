package nzbcast.server.settings

import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.InputType
import kotlinx.html.button
import kotlinx.html.checkBoxInput
import kotlinx.html.div
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.option
import kotlinx.html.passwordInput
import kotlinx.html.select
import kotlinx.html.span
import kotlinx.html.textInput

internal const val FLAG_TRUE = "1"
internal const val FLAG_FALSE = "0"
internal const val PART_CLEAR_API_KEY = "$CLEAR_PREFIX$SUFFIX_API_KEY"
internal const val PART_CLEAR_PASS = "$CLEAR_PREFIX$SUFFIX_PASS"
private const val SECRET_SET_PLACEHOLDER = "Set. Leave blank to keep it."
private const val SECRET_UNSET_PLACEHOLDER = "Not set"

internal fun FlowContent.cardHeader(
    displayPosition: Int,
    cardTitle: String,
    removeAttribute: String,
) {
    div("card-header") {
        div("card-title-wrap") {
            span("priority-badge") {
                attributes["data-priority"] = ""
                +"#$displayPosition"
            }
            span("card-title") {
                attributes["data-card-title"] = ""
                +cardTitle
            }
        }
        div("card-actions") {
            button(
                classes = "button-secondary",
                type = ButtonType.button,
            ) {
                attributes["data-move-up"] = ""
                +"Move Up"
            }
            button(
                classes = "button-secondary",
                type = ButtonType.button,
            ) {
                attributes["data-move-down"] = ""
                +"Move Down"
            }
            button(
                classes = "button-danger",
                type = ButtonType.button,
            ) {
                attributes[removeAttribute] = ""
                +"Remove"
            }
        }
    }
}

internal fun FlowContent.cardFooter(
    testAttributeName: String,
    testAttributeValue: String = "",
    buttonId: String? = null,
    resultId: String? = null,
) {
    div("card-footer") {
        div("test-row") {
            button(
                classes = "button-secondary",
                type = ButtonType.button,
            ) {
                buttonId?.let { id = it }
                attributes[testAttributeName] = testAttributeValue
                +"Test Connection"
            }
            span("test-result") {
                resultId?.let { id = it }
                attributes["data-test-result"] = ""
                attributes["hidden"] = ""
            }
        }
    }
}

internal fun FlowContent.inlineTestAction(
    buttonId: String,
    testKind: String,
    resultId: String,
) {
    button(
        classes = "button-secondary",
        type = ButtonType.button,
    ) {
        id = buttonId
        attributes["data-test"] = testKind
        +"Test"
    }
    span("test-result") {
        id = resultId
        attributes["hidden"] = ""
    }
}

internal fun FlowContent.textField(
    name: String,
    label: String,
    value: String,
    placeholder: String? = null,
    hint: String? = null,
    columns: Int = 6,
    required: Boolean = false,
    numeric: Boolean = false,
    errors: List<String> = emptyList(),
) {
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            htmlFor = name
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        textInput(name = name) {
            id = name
            this.value = value
            placeholder?.let { this.placeholder = it }
            if (numeric) attributes["inputmode"] = "numeric"
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = name,
            errors = errors,
        )
    }
}

internal fun FlowContent.selectField(
    name: String,
    label: String,
    selectedValue: String,
    choices: List<Pair<String, String>>,
    columns: Int = 6,
    errors: List<String> = emptyList(),
) {
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            htmlFor = name
            span("label") { +label }
        }
        select {
            id = name
            this.name = name
            for ((choice, choiceLabel) in choices) {
                option {
                    value = choice
                    selected = choice == selectedValue
                    +choiceLabel
                }
            }
        }
        fieldErrorSpan(
            fieldName = name,
            errors = errors,
        )
    }
}

internal fun FlowContent.secretField(
    name: String,
    label: String,
    hasSaved: Boolean,
    required: Boolean,
    hint: String? = null,
    columns: Int = 6,
    autocomplete: String = "off",
    errors: List<String> = emptyList(),
    clearName: String? = null,
    clearChecked: Boolean = false,
    testAction: (FlowContent.() -> Unit)? = null,
) {
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            htmlFor = name
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        passwordInput(name = name) {
            id = name
            attributes["autocomplete"] = autocomplete
            attributes["data-has-saved"] = if (hasSaved) FLAG_TRUE else FLAG_FALSE
            placeholder = if (hasSaved) SECRET_SET_PLACEHOLDER else SECRET_UNSET_PLACEHOLDER
        }
        if (clearName != null || testAction != null) {
            div("inline-actions") {
                if (clearName != null) {
                    label("clear-toggle") {
                        htmlFor = clearName
                        input(
                            type = InputType.checkBox,
                            name = clearName,
                        ) {
                            id = clearName
                            value = "true"
                            checked = clearChecked
                            attributes["data-clear-target"] = name
                        }
                        span { +"Clear saved value" }
                    }
                }
                testAction?.invoke(this)
            }
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = name,
            errors = errors,
        )
    }
}

internal fun FlowContent.cardTextField(
    prefix: String,
    part: String,
    label: String,
    value: String,
    placeholder: String? = null,
    hint: String? = null,
    columns: Int = 6,
    required: Boolean = false,
    numeric: Boolean = false,
    isTemplate: Boolean = false,
    errors: List<String> = emptyList(),
) {
    val fieldName = "$prefix$part"
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            attributes["data-for-part"] = part
            if (!isTemplate) htmlFor = fieldName
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        textInput {
            attributes["data-part"] = part
            if (!isTemplate) {
                name = fieldName
                id = fieldName
            }
            this.value = value
            placeholder?.let { this.placeholder = it }
            if (numeric) attributes["inputmode"] = "numeric"
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = if (isTemplate) null else fieldName,
            part = part,
            errors = errors,
        )
    }
}

internal fun FlowContent.cardSecretField(
    prefix: String,
    part: String,
    clearPart: String,
    clearName: String,
    label: String,
    hasSaved: Boolean,
    clearChecked: Boolean,
    required: Boolean,
    hint: String? = null,
    columns: Int = 6,
    isTemplate: Boolean = false,
    errors: List<String> = emptyList(),
) {
    val fieldName = "$prefix$part"
    val classes = fieldGroupClasses(
        columns = columns,
        errors = errors,
    )
    div(classes) {
        label {
            attributes["data-for-part"] = part
            if (!isTemplate) htmlFor = fieldName
            span("label") {
                +label
                if (required) span("required") { +"*" }
            }
        }
        passwordInput {
            attributes["data-part"] = part
            attributes["autocomplete"] = "off"
            if (!isTemplate) {
                name = fieldName
                id = fieldName
            }
            placeholder = if (hasSaved) SECRET_SET_PLACEHOLDER else SECRET_UNSET_PLACEHOLDER
        }
        if (hasSaved && !isTemplate) {
            div("inline-actions") {
                label("clear-toggle") {
                    attributes["data-for-part"] = clearPart
                    htmlFor = clearName
                    input(
                        type = InputType.checkBox,
                        name = clearName,
                    ) {
                        id = clearName
                        value = "true"
                        checked = clearChecked
                        attributes["data-part"] = clearPart
                        attributes["data-clear-target"] = fieldName
                    }
                    span { +"Clear saved value" }
                }
            }
        }
        hint?.let { span("hint") { +it } }
        fieldErrorSpan(
            fieldName = if (isTemplate) null else fieldName,
            part = part,
            errors = errors,
        )
    }
}

internal fun FlowContent.cardCheckboxField(
    prefix: String,
    part: String,
    label: String,
    checked: Boolean,
    columns: Int = 2,
    isTemplate: Boolean = false,
) {
    val fieldName = "$prefix$part"
    div("field-group span$columns checkbox-field") {
        hiddenInput {
            attributes["data-part"] = "${part}_HIDDEN"
            if (!isTemplate) name = fieldName
            value = "false"
        }
        label("checkbox-row") {
            attributes["data-for-part"] = part
            if (!isTemplate) htmlFor = fieldName
            checkBoxInput {
                attributes["data-part"] = part
                if (!isTemplate) {
                    name = fieldName
                    id = fieldName
                }
                value = "true"
                this.checked = checked
            }
            span { +label }
        }
    }
}

internal fun FlowContent.fieldErrorSpan(
    fieldName: String?,
    errors: List<String>,
    part: String? = null,
    elementId: String? = null,
) {
    span("field-error") {
        elementId?.let { id = it }
        part?.let { attributes["data-error-part"] = it }
        fieldName?.let { attributes["data-error-for"] = it }
        if (errors.isEmpty()) attributes["hidden"] = ""
        +errors.joinToString(" ")
    }
}

internal fun FlowContent.healthCheckButton(label: String) {
    button(
        classes = "health-check",
        type = ButtonType.button,
    ) {
        attributes["data-health-check"] = ROUTE_HEALTH
        attributes["aria-live"] = "polite"
        span("health-label") { +label }
        span("health-icon") {
            attributes["data-health-icon"] = ""
            attributes["aria-hidden"] = "true"
        }
    }
}

private fun fieldGroupClasses(
    columns: Int,
    errors: List<String>,
): String = buildString {
    append("field-group span$columns")
    if (errors.isNotEmpty()) append(" field-invalid")
}
