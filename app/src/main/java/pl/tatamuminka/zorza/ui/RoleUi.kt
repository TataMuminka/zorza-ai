package pl.tatamuminka.zorza.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.tatamuminka.zorza.R
import pl.tatamuminka.zorza.settings.ChatRole
import pl.tatamuminka.zorza.settings.RoleCatalog

fun builtinRoleNameRes(id: String): Int = when (id) {
    RoleCatalog.DEVELOPER_ID -> R.string.role_developer
    RoleCatalog.TRANSLATOR_ID -> R.string.role_translator
    RoleCatalog.ANALYST_ID -> R.string.role_analyst
    else -> R.string.role_default
}

@Composable
fun roleDisplayName(role: ChatRole): String =
    if (role.builtin) stringResource(builtinRoleNameRes(role.id)) else role.name
