package com.ruankezhu.app.components

import android.util.Log
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.ruankezhu.app.R
import com.ruankezhu.app.entity.ChaoxingCourseEntity
import com.ruankezhu.app.ui.theme.AppColors
import com.ruankezhu.app.ui.theme.CardShape
import com.ruankezhu.app.utilities.isDevelopedMode

@Composable
fun CourseInfoColumnCard(
    course: ChaoxingCourseEntity,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
    mergedCount: Int = 1,
    mergedClassIds: List<Int>? = null,
    onPreferredResort: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = AppColors.SurfaceWhite),
        border = BorderStroke(0.8.dp, AppColors.Hair),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Start,
                modifier = Modifier.fillMaxWidth()
            ) {
                AsyncImage(
                    remember(course) { course.imageUrl.replace("http://", "https://") },
                    imageLoader = imageLoader,
                    contentScale = ContentScale.FillHeight,
                    contentDescription = null,
                    modifier = Modifier
                        .size(55.dp)
                        .clip(
                            RoundedCornerShape(12.dp)
                        ),
                    onError = {
                        Log.w("CourseInfoColumnCard", "Error loading image: ${it.result}")
                    }
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(horizontalAlignment = Alignment.Start, modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            remember(course) { course.courseName.replace("\n", "") },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (mergedCount > 1) {
                            Text(
                                "(x$mergedCount)",
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                color = AppColors.Titanium2,
                                modifier = Modifier.padding(start = 2.dp)
                            )
                        }
                    }
                    if (!course.teacherName.isNullOrBlank()) {
                        Text(
                            remember(course) { course.teacherName.replace("\n", "") },
                            fontSize = 13.sp,
                            color = AppColors.Titanium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!course.schools.isNullOrBlank()) {
                        Text(
                            remember(course) { course.schools.replace("\n", "") },
                            fontSize = 12.sp,
                            color = AppColors.Titanium2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val animTint by animateColorAsState(
                    targetValue = if (course.isPreferred.value) {
                        AppColors.Jade
                    } else {
                        AppColors.Titanium2
                    }
                )
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    painterResource(R.drawable.ic_star_fill),
                    null,
                    tint = animTint,
                    modifier = Modifier.clickable {
                        course.isPreferred.value = !course.isPreferred.value
                        onPreferredResort(course.isPreferred.value)
                    })
            }
            if (isDevelopedMode)
                Text(
                    remember(course, mergedClassIds) {
                        if (mergedClassIds != null && mergedClassIds.size > 1) {
                            "classId: [${mergedClassIds.joinToString(", ")}], courseId：${course.courseId}"
                        } else {
                            "classId: ${course.classId}, courseId：${course.courseId}"
                        }
                    },
                    fontSize = 10.sp,
                    lineHeight = 10.sp,
                    color = AppColors.Titanium2,
                    modifier = Modifier.padding(top = 4.dp)
                )

        }
    }
    Spacer(modifier = Modifier.height(8.dp))
}