package com.dianahilton.temper.ui.moderation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dianahilton.temper.data.model.DBReport
import com.dianahilton.temper.data.util.prettyTimestamp
import com.dianahilton.temper.ui.components.GreenTopBar
import com.dianahilton.temper.ui.components.SectionLabel
import com.dianahilton.temper.ui.theme.Temper
import com.dianahilton.temper.ui.theme.cardStyle
import com.dianahilton.temper.ui.theme.noRippleClickable

/**
 * Moderator dashboard, ported from iOS `ModerationView`: a list of pending reports
 * (resolve / dismiss), the on-demand brand-standardization job, and entry points into
 * the tasting-flight + bar-affiliate catalog editors. Only reachable when the profile's
 * role is moderator/admin; the server re-enforces on every write.
 */
@Composable
fun ModerationScreen(
    onBack: () -> Unit,
    onManageFlights: () -> Unit,
    onManageAffiliates: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ModerationViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()

    Column(modifier.fillMaxSize().background(Temper.colors.pageBg)) {
        GreenTopBar("Moderation", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Brand standardization
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Tools")
                Row(
                    Modifier.fillMaxWidth().cardStyle().noRippleClickable { viewModel.standardizeBrands() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Filled.AutoFixHigh, null, tint = Temper.colors.green, modifier = Modifier.size(20.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Standardize Brand Names", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
                        Text("Merge brand spelling variants now (AI)", fontSize = 12.sp, color = Temper.colors.earth)
                    }
                    if (state.isStandardizing) CircularProgressIndicator(color = Temper.colors.green, modifier = Modifier.size(18.dp))
                }
                state.statusMessage?.let {
                    Text(it, fontSize = 13.sp, color = Temper.colors.green)
                }
            }

            // Catalog editors
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Catalog")
                CatalogRow(Icons.Filled.Layers, "Tasting Flights", "Create and edit curated flights", onManageFlights)
                CatalogRow(Icons.Filled.Link, "Bar Affiliates", "Manage Shop / purchase links", onManageAffiliates)
            }

            // Reports
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Reported posts")
                when {
                    state.isLoading -> Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Temper.colors.green)
                    }
                    state.reports.isEmpty() -> Text("No pending reports.", fontSize = 14.sp, color = Temper.colors.earth)
                    else -> state.reports.forEach { report ->
                        ReportCard(report, onResolve = { viewModel.resolve(report) }, onDismiss = { viewModel.dismissReport(report) })
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun CatalogRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().cardStyle().noRippleClickable(onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = Temper.colors.green, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Temper.colors.brown)
            Text(subtitle, fontSize = 12.sp, color = Temper.colors.earth)
        }
        Icon(Icons.Filled.ChevronRight, null, tint = Temper.colors.earth.copy(alpha = 0.4f), modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ReportCard(report: DBReport, onResolve: () -> Unit, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth().cardStyle(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Shield, null, tint = Temper.colors.orange, modifier = Modifier.size(16.dp))
            Text(report.reason.replaceFirstChar { it.uppercase() }, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Temper.colors.brown)
            Spacer(Modifier.weight(1f))
            report.created_at?.let { Text(prettyTimestamp(it), fontSize = 11.sp, color = Temper.colors.earth) }
        }
        report.details?.takeIf { it.isNotEmpty() }?.let {
            Text(it, fontSize = 13.sp, color = Temper.colors.brown)
        }
        Text("Bar: ${report.bar_id}", fontSize = 11.sp, color = Temper.colors.earth.copy(alpha = 0.7f), maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionChip("Resolve", Temper.colors.green, Modifier.weight(1f), onResolve)
            ActionChip("Dismiss", Temper.colors.earth, Modifier.weight(1f), onDismiss)
        }
    }
}

@Composable
private fun ActionChip(label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .noRippleClickable(onClick)
            .padding(vertical = 9.dp),
    )
}
