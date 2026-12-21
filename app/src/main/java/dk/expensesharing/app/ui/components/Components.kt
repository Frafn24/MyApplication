package dk.expensesharing.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dk.expensesharing.app.ui.Format

@Composable
fun AuthTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    icon: ImageVector,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(imageVector = icon, contentDescription = null) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled
    ) {
        Text(text)
    }
}

/** A short error or info text, e.g. when data could not be loaded from the database. */
@Composable
fun StatusMessage(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        fontSize = 12.sp,
        textAlign = TextAlign.Center
    )
}

/**
 * The bottom of a form, fixed below its scrolling content: the main button (and its
 * status message) are always visible, and the form scrolls above them instead of
 * being hidden behind them. Use as a Scaffold's bottomBar.
 */
@Composable
fun BottomActionBar(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 28.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider()
        Column(
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 12.dp),
            content = content
        )
    }
}

/**
 * Fills the screen like a plain Column (so weight() spacers still push content to the
 * bottom), but scrolls when the content does not fit, e.g. on a small phone or while
 * the keyboard is open. [modifier] is applied to the column inside the scroll area.
 */
@Composable
fun FullHeightScrollColumn(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .then(modifier),
            horizontalAlignment = horizontalAlignment,
            content = content
        )
    }
}

private val AvatarBackground = Color(0xFFE5E7EB)
private val AvatarText = Color(0xFF111827)

/**
 * A round profile picture with the person's initials ("Lucas Barlach" -> "LB").
 * Shows a person icon while the name is unknown. With [onClick] it is a button,
 * read out by screen readers as [clickLabel].
 */
@Composable
fun Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    onClick: (() -> Unit)? = null,
    clickLabel: String = "Open profile"
) {
    val initials = Format.initials(name)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(AvatarBackground)
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = clickLabel, role = Role.Button, onClick = onClick)
                        .semantics { contentDescription = clickLabel }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (initials.isEmpty()) {
            Icon(
                Icons.Default.Person,
                contentDescription = null,
                tint = AvatarText,
                modifier = Modifier.size(size * 0.6f)
            )
        } else {
            Text(
                text = initials,
                color = AvatarText,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.38f).sp,
                maxLines = 1
            )
        }
    }
}
