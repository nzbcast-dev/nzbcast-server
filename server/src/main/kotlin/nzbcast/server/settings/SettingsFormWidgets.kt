package nzbcast.server.settings

import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.InputType
import kotlinx.html.button
import kotlinx.html.checkBoxInput
import kotlinx.html.div
import kotlinx.html.fieldSet
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.legend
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
    div(SettingsHtml.Css.CARD_HEADER) {
        div(SettingsHtml.Css.CARD_TITLE_WRAP) {
            span(SettingsHtml.Css.PRIORITY_BADGE) {
                attributes[SettingsHtml.Attr.DATA_PRIORITY] = ""
                +"#$displayPosition"
            }
            span(SettingsHtml.Css.CARD_TITLE) {
                attributes[SettingsHtml.Attr.DATA_CARD_TITLE] = ""
                +cardTitle
            }
        }
        div(SettingsHtml.Css.CARD_ACTIONS) {
            button(
                classes = SettingsHtml.Css.BUTTON_SECONDARY,
                type = ButtonType.button,
            ) {
                attributes[SettingsHtml.Attr.DATA_MOVE_UP] = ""
                +"Move Up"
            }
            button(
                classes = SettingsHtml.Css.BUTTON_SECONDARY,
                type = ButtonType.button,
            ) {
                attributes[SettingsHtml.Attr.DATA_MOVE_DOWN] = ""
                +"Move Down"
            }
            button(
                classes = SettingsHtml.Css.BUTTON_DANGER,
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
    div(SettingsHtml.Css.CARD_FOOTER) {
        div(SettingsHtml.Css.TEST_ROW) {
            button(
                classes = SettingsHtml.Css.BUTTON_SECONDARY,
                type = ButtonType.button,
            ) {
                buttonId?.let { id = it }
                attributes[testAttributeName] = testAttributeValue
                +"Test Connection"
            }
            span(SettingsHtml.Css.TEST_RESULT) {
                resultId?.let { id = it }
                attributes[SettingsHtml.Attr.DATA_TEST_RESULT] = ""
                attributes[SettingsHtml.Attr.HIDDEN] = ""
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
        classes = SettingsHtml.Css.BUTTON_SECONDARY,
        type = ButtonType.button,
    ) {
        id = buttonId
        attributes[SettingsHtml.Attr.DATA_TEST] = testKind
        +"Test"
    }
    span(SettingsHtml.Css.TEST_RESULT) {
        id = resultId
        attributes[SettingsHtml.Attr.HIDDEN] = ""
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
            span(SettingsHtml.Css.LABEL) {
                +label
                if (required) span(SettingsHtml.Css.REQUIRED) { +"*" }
            }
        }
        textInput(name = name) {
            id = name
            this.value = value
            placeholder?.let { this.placeholder = it }
            if (numeric) attributes[SettingsHtml.Attr.INPUTMODE] = SettingsHtml.Attr.INPUTMODE_NUMERIC
        }
        hint?.let { span(SettingsHtml.Css.HINT) { +it } }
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
            span(SettingsHtml.Css.LABEL) { +label }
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

/**
 * Checkboxes that share [name], sent once for each ticked one. A blank is always sent too, so a form with none ticked
 * differs from one without the field.
 */
internal fun FlowContent.checkboxGroupField(
    name: String,
    label: String,
    selectedValues: Set<String>,
    choices: List<Pair<String, String>>,
    errors: List<String> = emptyList(),
) {
    val classes = fieldGroupClasses(
        columns = 6,
        errors = errors,
    )
    fieldSet("$classes ${SettingsHtml.Css.CHECKBOX_GROUP}") {
        id = name
        legend(SettingsHtml.Css.LABEL) { +label }
        hiddenInput(name = name) { value = "" }
        div(SettingsHtml.Css.CHECKBOX_CHOICES) {
            for ([choice, choiceLabel] in choices) {
                label(SettingsHtml.Css.CHECKBOX_ROW) {
                    checkBoxInput(name = name) {
                        value = choice
                        checked = choice in selectedValues
                    }
                    span { +choiceLabel }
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
    autocomplete: String = SettingsHtml.Attr.AUTOCOMPLETE_OFF,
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
            span(SettingsHtml.Css.LABEL) {
                +label
                if (required) span(SettingsHtml.Css.REQUIRED) { +"*" }
            }
        }
        passwordInput(name = name) {
            id = name
            attributes[SettingsHtml.Attr.AUTOCOMPLETE] = autocomplete
            attributes[SettingsHtml.Attr.DATA_HAS_SAVED] = if (hasSaved) FLAG_TRUE else FLAG_FALSE
            placeholder = if (hasSaved) SECRET_SET_PLACEHOLDER else SECRET_UNSET_PLACEHOLDER
        }
        if (clearName != null || testAction != null) {
            div(SettingsHtml.Css.INLINE_ACTIONS) {
                if (clearName != null) {
                    label(SettingsHtml.Css.CLEAR_TOGGLE) {
                        htmlFor = clearName
                        input(
                            type = InputType.checkBox,
                            name = clearName,
                        ) {
                            id = clearName
                            value = SettingsHtml.Doc.BOOL_TRUE
                            checked = clearChecked
                            attributes[SettingsHtml.Attr.DATA_CLEAR_TARGET] = name
                        }
                        span { +"Clear saved value" }
                    }
                }
                testAction?.invoke(this)
            }
        }
        hint?.let { span(SettingsHtml.Css.HINT) { +it } }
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
            attributes[SettingsHtml.Attr.DATA_FOR_PART] = part
            if (!isTemplate) htmlFor = fieldName
            span(SettingsHtml.Css.LABEL) {
                +label
                if (required) span(SettingsHtml.Css.REQUIRED) { +"*" }
            }
        }
        textInput {
            attributes[SettingsHtml.Attr.DATA_PART] = part
            if (!isTemplate) {
                name = fieldName
                id = fieldName
            }
            this.value = value
            placeholder?.let { this.placeholder = it }
            if (numeric) attributes[SettingsHtml.Attr.INPUTMODE] = SettingsHtml.Attr.INPUTMODE_NUMERIC
        }
        hint?.let { span(SettingsHtml.Css.HINT) { +it } }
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
            attributes[SettingsHtml.Attr.DATA_FOR_PART] = part
            if (!isTemplate) htmlFor = fieldName
            span(SettingsHtml.Css.LABEL) {
                +label
                if (required) span(SettingsHtml.Css.REQUIRED) { +"*" }
            }
        }
        passwordInput {
            attributes[SettingsHtml.Attr.DATA_PART] = part
            attributes[SettingsHtml.Attr.AUTOCOMPLETE] = SettingsHtml.Attr.AUTOCOMPLETE_OFF
            if (!isTemplate) {
                name = fieldName
                id = fieldName
            }
            placeholder = if (hasSaved) SECRET_SET_PLACEHOLDER else SECRET_UNSET_PLACEHOLDER
        }
        if (hasSaved && !isTemplate) {
            div(SettingsHtml.Css.INLINE_ACTIONS) {
                label(SettingsHtml.Css.CLEAR_TOGGLE) {
                    attributes[SettingsHtml.Attr.DATA_FOR_PART] = clearPart
                    htmlFor = clearName
                    input(
                        type = InputType.checkBox,
                        name = clearName,
                    ) {
                        id = clearName
                        value = SettingsHtml.Doc.BOOL_TRUE
                        checked = clearChecked
                        attributes[SettingsHtml.Attr.DATA_PART] = clearPart
                        attributes[SettingsHtml.Attr.DATA_CLEAR_TARGET] = fieldName
                    }
                    span { +"Clear saved value" }
                }
            }
        }
        hint?.let { span(SettingsHtml.Css.HINT) { +it } }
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
    val classes =
        "${SettingsHtml.Css.FIELD_GROUP} ${SettingsHtml.Css.span(columns)} ${SettingsHtml.Css.CHECKBOX_FIELD}"
    div(classes) {
        hiddenInput {
            attributes[SettingsHtml.Attr.DATA_PART] = "$part${SettingsHtml.Doc.HIDDEN_PART_SUFFIX}"
            if (!isTemplate) name = fieldName
            value = SettingsHtml.Doc.BOOL_FALSE
        }
        label(SettingsHtml.Css.CHECKBOX_ROW) {
            attributes[SettingsHtml.Attr.DATA_FOR_PART] = part
            if (!isTemplate) htmlFor = fieldName
            checkBoxInput {
                attributes[SettingsHtml.Attr.DATA_PART] = part
                if (!isTemplate) {
                    name = fieldName
                    id = fieldName
                }
                value = SettingsHtml.Doc.BOOL_TRUE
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
    span(SettingsHtml.Css.FIELD_ERROR) {
        elementId?.let { id = it }
        part?.let { attributes[SettingsHtml.Attr.DATA_ERROR_PART] = it }
        fieldName?.let { attributes[SettingsHtml.Attr.DATA_ERROR_FOR] = it }
        if (errors.isEmpty()) attributes[SettingsHtml.Attr.HIDDEN] = ""
        +errors.joinToString(" ")
    }
}

internal fun FlowContent.healthCheckButton(label: String) {
    button(
        classes = SettingsHtml.Css.HEALTH_CHECK,
        type = ButtonType.button,
    ) {
        attributes[SettingsHtml.Attr.DATA_HEALTH_CHECK] = ROUTE_HEALTH
        attributes[SettingsHtml.Attr.ARIA_LIVE] = SettingsHtml.Attr.ARIA_LIVE_POLITE
        span(SettingsHtml.Css.HEALTH_LABEL) { +label }
        span(SettingsHtml.Css.HEALTH_ICON) {
            attributes[SettingsHtml.Attr.DATA_HEALTH_ICON] = ""
            attributes[SettingsHtml.Attr.ARIA_HIDDEN] = SettingsHtml.Doc.BOOL_TRUE
        }
    }
}

private fun fieldGroupClasses(
    columns: Int,
    errors: List<String>,
): String = buildString {
    append("${SettingsHtml.Css.FIELD_GROUP} ${SettingsHtml.Css.span(columns)}")
    if (errors.isNotEmpty()) append(" ${SettingsHtml.Css.FIELD_INVALID}")
}
