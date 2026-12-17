package com.videshkarmakar.melofy.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.videshkarmakar.melofy.R
import com.videshkarmakar.melofy.ui.theme.ExpressivePillShape

private val creditThumbShape = RoundedCornerShape(18.dp)

/**
 * The compact entry pinned at the top of Settings. Tapping it opens the full
 * [DeveloperCreditsScreen] so the long-form credits never push the actual
 * settings off the screen.
 */
@Composable
fun DeveloperCreditCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardOuterShape)
            .clickable(onClick = onClick),
        shape = CardOuterShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.developer_portrait),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(creditThumbShape),
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.credits_title).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    text = stringResource(R.string.credits_name),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.credits_role),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperCreditsScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.credits_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.credits_back),
                        )
                    }
                },
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            CreditHero()

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CreditParagraph(stringResource(R.string.credits_intro_first))
                CreditParagraph(stringResource(R.string.credits_intro_second))
            }

            CreditSection(stringResource(R.string.credits_about_title)) {
                CreditParagraph(stringResource(R.string.credits_about_first))
                CreditParagraph(stringResource(R.string.credits_about_second))
                CreditParagraph(stringResource(R.string.credits_about_third))
            }

            CreditSection(stringResource(R.string.credits_philosophy_title)) {
                CreditParagraph(stringResource(R.string.credits_philosophy_intro))
                CreditParagraph(stringResource(R.string.credits_philosophy_list_intro))
                CreditValue(
                    R.string.credits_philosophy_innovation_title,
                    R.string.credits_philosophy_innovation_body,
                )
                CreditValue(
                    R.string.credits_philosophy_simplicity_title,
                    R.string.credits_philosophy_simplicity_body,
                )
                CreditValue(
                    R.string.credits_philosophy_performance_title,
                    R.string.credits_philosophy_performance_body,
                )
                CreditValue(
                    R.string.credits_philosophy_experience_title,
                    R.string.credits_philosophy_experience_body,
                )
                CreditValue(
                    R.string.credits_philosophy_improvement_title,
                    R.string.credits_philosophy_improvement_body,
                )
            }

            CreditSection(stringResource(R.string.credits_commitment_title)) {
                CreditParagraph(stringResource(R.string.credits_commitment_first))
                CreditParagraph(stringResource(R.string.credits_commitment_second))
                CreditParagraph(stringResource(R.string.credits_commitment_third))
            }

            CreditSection(stringResource(R.string.credits_message_title)) {
                CreditParagraph(stringResource(R.string.credits_message_first))
                CreditParagraph(stringResource(R.string.credits_message_second))
                CreditParagraph(stringResource(R.string.credits_message_third))
                CreditParagraph(stringResource(R.string.credits_message_fourth))
                CreditParagraph(stringResource(R.string.credits_message_fifth))
                CreditParagraph(stringResource(R.string.credits_message_sixth))
            }

            Surface(
                shape = ExpressivePillShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.credits_tagline),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }

            CreditSection(stringResource(R.string.credits_info_title)) {
                CreditInfo(R.string.credits_info_developer, R.string.credits_info_developer_value)
                CreditInfo(R.string.credits_info_role, R.string.credits_info_role_value)
                CreditInfo(R.string.credits_info_contribution, R.string.credits_info_contribution_value)
                CreditInfo(R.string.credits_info_philosophy, R.string.credits_info_philosophy_value)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.credits_creation).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.credits_copyright),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = stringResource(R.string.credits_thanks),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun CreditHero() {
    Card(
        shape = CardOuterShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column {
            Image(
                painter = painterResource(R.drawable.developer_portrait),
                contentDescription = stringResource(R.string.credits_portrait_description),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.credits_title).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.sp,
                )
                Text(
                    text = stringResource(R.string.credits_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.credits_role),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.credits_by).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

