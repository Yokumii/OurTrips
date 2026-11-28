package cn.yokumi.ourtrips.core.media

import javax.inject.Qualifier

/** 认证媒体（空间图片/SVG）的磁盘缓存目录。 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class MediaCacheDirectory

/** QQ 头像的磁盘缓存目录。 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class AvatarCacheDirectory
