package com.mathflow.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mathflow.app.engine.UserVariable
import com.mathflow.app.engine.UserVariableManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Base64

private val Context.userVariablesDataStore by preferencesDataStore(name = "mathflow_variables")

class UserVariableRepository(private val context: Context) {
    private val variablesKey = stringPreferencesKey("user_variables_v1")

    val variables: Flow<Map<String, UserVariable>> = context.userVariablesDataStore.data.map { prefs ->
        decodeVariables(prefs[variablesKey].orEmpty())
    }

    suspend fun saveVariable(variable: UserVariable) {
        if (!UserVariableManager.isValidVariableName(variable.name)) return
        context.userVariablesDataStore.edit { prefs ->
            val current = decodeVariables(prefs[variablesKey].orEmpty()).toMutableMap()
            val duplicateKeys = current.keys.filter { it.equals(variable.name, ignoreCase = true) && it != variable.name }
            duplicateKeys.forEach { current.remove(it) }
            current[variable.name] = variable
            prefs[variablesKey] = encodeVariables(current)
        }
    }

    suspend fun deleteVariable(name: String) {
        context.userVariablesDataStore.edit { prefs ->
            val current = decodeVariables(prefs[variablesKey].orEmpty()).toMutableMap()
            current.remove(name)
            prefs[variablesKey] = encodeVariables(current)
        }
    }

    suspend fun clearAll() {
        context.userVariablesDataStore.edit { prefs ->
            prefs.remove(variablesKey)
        }
    }

    companion object {
        internal fun encodeVariables(variables: Map<String, UserVariable>): String {
            if (variables.isEmpty()) return ""
            return variables.values.joinToString("\n") { v ->
                val n = b64Encode(v.name)
                val e = b64Encode(v.expression)
                val d = b64Encode(v.displayValue)
                val c = if (v.isComplex) "1" else "0"
                "$n:$e:$d:$c"
            }
        }

        internal fun decodeVariables(raw: String): Map<String, UserVariable> {
            if (raw.isBlank()) return emptyMap()
            val out = linkedMapOf<String, UserVariable>()
            raw.lineSequence().forEach { line ->
                if (line.isBlank()) return@forEach
                val parts = line.split(':')
                if (parts.size < 4) return@forEach
                val name = runCatching { b64Decode(parts[0]) }.getOrNull().orEmpty()
                val expr = runCatching { b64Decode(parts[1]) }.getOrNull().orEmpty()
                val disp = runCatching { b64Decode(parts[2]) }.getOrNull().orEmpty()
                val isComplex = parts[3] == "1"
                if (name.isNotBlank() && expr.isNotBlank() && UserVariableManager.isValidVariableName(name)) {
                    out[name] = UserVariable(name = name, expression = expr, displayValue = disp, isComplex = isComplex)
                }
            }
            return out
        }

        private fun b64Encode(text: String): String =
            Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

        private fun b64Decode(encoded: String): String =
            String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
    }
}
