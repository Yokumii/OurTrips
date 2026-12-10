package cn.yokumi.ourtrips.core.testing

import cn.yokumi.ourtrips.core.config.ServerConfig
import cn.yokumi.ourtrips.core.data.preferences.LastSpaceStore
import cn.yokumi.ourtrips.core.data.preferences.MapSettings
import cn.yokumi.ourtrips.core.data.preferences.MapSettingsStore
import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettings
import cn.yokumi.ourtrips.core.data.preferences.PlaybackSettingsStore
import cn.yokumi.ourtrips.core.media.MediaPreloader
import cn.yokumi.ourtrips.core.model.AcceptInviteResponse
import cn.yokumi.ourtrips.core.model.AuthMeResponse
import cn.yokumi.ourtrips.core.model.AuthSessionResponse
import cn.yokumi.ourtrips.core.model.CreateBillRequest
import cn.yokumi.ourtrips.core.model.CreateMomentRequest
import cn.yokumi.ourtrips.core.model.CreatePlaceRequest
import cn.yokumi.ourtrips.core.model.CreateSpaceResponse
import cn.yokumi.ourtrips.core.model.CreateTripRequest
import cn.yokumi.ourtrips.core.model.CreateTripResponse
import cn.yokumi.ourtrips.core.model.InvitePreviewDTO
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.PlaceDTO
import cn.yokumi.ourtrips.core.model.RouteSyncResponse
import cn.yokumi.ourtrips.core.model.SeedDemoResponse
import cn.yokumi.ourtrips.core.model.SpaceDTO
import cn.yokumi.ourtrips.core.model.SpaceInviteDTO
import cn.yokumi.ourtrips.core.model.SpaceRole
import cn.yokumi.ourtrips.core.model.SpaceSnapshotDTO
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.model.UpdateMomentRequest
import cn.yokumi.ourtrips.core.model.UpdateSpaceRequest
import cn.yokumi.ourtrips.core.model.UpdateTripRequest
import cn.yokumi.ourtrips.core.model.UserDTO
import cn.yokumi.ourtrips.core.network.ApiClient
import cn.yokumi.ourtrips.core.security.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 测试用的最小数据，字段取值不影响被测逻辑。 */
object Fixtures {
    val origin: String = ServerConfig.currentOrigin
    val userId: String = "usr_test"

    fun user(id: String = userId): UserDTO = UserDTO(
        id = id,
        email = "user@example.com",
        name = "测试用户",
        avatarColor = "#3b82f6",
        createdAt = "2026-01-01T00:00:00.000Z",
    )

    fun space(slug: String, name: String = slug): SpaceDTO = SpaceDTO(
        id = "spc_$slug",
        slug = slug,
        name = name,
        type = SpaceType.PERSONAL,
        description = "",
        role = SpaceRole.OWNER,
        memberCount = 1,
        hasMapboxToken = false,
        mapboxToken = null,
        createdAt = "2026-01-01T00:00:00.000Z",
    )

    fun snapshot(slug: String, spaceName: String = slug): SpaceSnapshotDTO = SpaceSnapshotDTO(
        space = space(slug, spaceName),
        effectiveMapboxToken = "",
        members = emptyList(),
        places = emptyList(),
        trips = emptyList(),
        moments = emptyList(),
        bills = emptyList(),
    )
}

/** 内存里的令牌存储，记录每个 origin 当前保存的令牌。 */
class FakeSessionStore : SessionStore {
    val tokens = mutableMapOf<String, String>()

    override suspend fun loadToken(origin: String): String? = tokens[origin]

    override suspend fun saveToken(token: String, origin: String) {
        tokens[origin] = token
    }

    override suspend fun clearToken(origin: String) {
        tokens.remove(origin)
    }
}

/** 内存里的"上次打开的空间"记录。 */
class FakeLastSpaceStore : LastSpaceStore {
    val slugs = mutableMapOf<String, String>()

    override suspend fun slug(origin: String, userId: String): String? = slugs["$origin::$userId"]

    override suspend fun set(origin: String, userId: String, slug: String) {
        slugs["$origin::$userId"] = slug
    }
}

/** 内存里的地图显示设置替身。 */
class FakeMapSettingsStore(initial: MapSettings = MapSettings.Default) : MapSettingsStore {
    private val _settings = MutableStateFlow(initial)
    override val settings: StateFlow<MapSettings> = _settings.asStateFlow()

    override suspend fun ensureLoaded() = Unit

    override suspend fun update(transform: (MapSettings) -> MapSettings) {
        _settings.update(transform)
    }

    override suspend fun reset() {
        _settings.value = MapSettings.Default
    }
}

/** 内存里的回放偏好设置替身。 */
class FakePlaybackSettingsStore(
    initial: PlaybackSettings = PlaybackSettings.Default,
    private val onEnsureLoaded: (suspend () -> PlaybackSettings?)? = null,
) : PlaybackSettingsStore {
    private val _settings = MutableStateFlow(initial)
    override val settings: StateFlow<PlaybackSettings> = _settings.asStateFlow()

    override suspend fun ensureLoaded() {
        val loaded = onEnsureLoaded?.invoke() ?: return
        _settings.value = loaded.copy(speed = PlaybackSettings.normalizeSpeed(loaded.speed))
    }

    override suspend fun update(transform: (PlaybackSettings) -> PlaybackSettings) {
        _settings.update { current ->
            val next = transform(current)
            next.copy(speed = PlaybackSettings.normalizeSpeed(next.speed))
        }
    }
}

/** 记录预热路径的媒体预加载替身。 */
class FakeMediaPreloader : MediaPreloader {
    val preloadedPaths = mutableListOf<String>()

    override suspend fun preload(path: String, mimeTypeHint: String?) {
        preloadedPaths += path
    }
}

/**
 * 可编程的 [ApiClient] 替身：每个接口的返回值由对应的 `on…` lambda 决定，默认返回空结果。
 * [calls] 按顺序记录被调用的接口，[requestedSlugs] 记录请求过快照的空间。
 */
class FakeApiClient : ApiClient {
    var token: String? = null
        private set
    private var installedUnauthorizedHandler: (suspend () -> Unit)? = null

    /** 当前登记的 401 回调；测试里可以直接调用它来模拟网络层的会话失效通知。 */
    val unauthorizedHandler: (suspend () -> Unit)?
        get() = installedUnauthorizedHandler

    var onMe: suspend () -> AuthMeResponse = { AuthMeResponse() }
    var onLogin: suspend () -> AuthSessionResponse = { AuthSessionResponse(Fixtures.user()) }
    var onRegister: suspend () -> AuthSessionResponse = { AuthSessionResponse(Fixtures.user()) }
    var onSnapshot: suspend (slug: String) -> SpaceSnapshotDTO = { Fixtures.snapshot(it) }
    var onSpaces: suspend () -> List<SpaceDTO> = { emptyList() }
    var onPreviewInvite: suspend () -> InvitePreviewDTO =
        { InvitePreviewDTO("ABCD2345", SpaceRole.MEMBER, "团队", "team", "") }
    var onAcceptInvite: suspend () -> AcceptInviteResponse = { AcceptInviteResponse("team") }
    var onCreateSpace: suspend (name: String, description: String) -> CreateSpaceResponse = { name, _ ->
        val created = Fixtures.space(slug = "org-new", name = name)
        CreateSpaceResponse(space = created, spaces = listOf(created))
    }
    var onUpdateSpace: suspend (slug: String, payload: UpdateSpaceRequest) -> List<SpaceDTO> = { slug, _ ->
        listOf(Fixtures.space(slug))
    }
    var onListInvites: suspend (slug: String) -> List<SpaceInviteDTO> = { emptyList() }
    var onCreateInvite: suspend (slug: String, role: String, maxUses: Int?, expiresInDays: Int?) -> SpaceInviteDTO =
        { _, _, maxUses, _ ->
            SpaceInviteDTO(
                id = "inv_1",
                code = "JOIN1234",
                role = SpaceRole.MEMBER,
                maxUses = maxUses,
                usedCount = 0,
                expiresAt = null,
                createdAt = "2026-01-01T00:00:00.000Z",
            )
        }
    var onDeleteInvite: suspend (slug: String, inviteId: String) -> Unit = { _, _ -> }
    var onRemoveMember: suspend (slug: String, userId: String) -> Unit = { _, _ -> }
    var onSeedDemo: suspend (slug: String) -> SeedDemoResponse = { SeedDemoResponse(ok = true) }
    var onCreateBill: suspend (slug: String, payload: CreateBillRequest) -> String = { _, _ -> "bill_1" }
    var onDeleteBill: suspend (slug: String, billId: String) -> Unit = { _, _ -> }
    var onCreatePlace: suspend (slug: String, payload: CreatePlaceRequest) -> PlaceDTO = { _, payload ->
        PlaceDTO(
            id = "plc_1",
            spaceId = "spc_1",
            name = payload.name,
            latitude = payload.latitude,
            longitude = payload.longitude,
            kind = payload.kind,
            province = payload.province,
            city = payload.city,
            district = payload.district,
            note = payload.note,
            createdBy = Fixtures.userId,
            updatedAt = "2026-01-01T00:00:00.000Z",
        )
    }
    var onDeletePlace: suspend (slug: String, placeId: String) -> Unit = { _, _ -> }
    var onCreateMoment: suspend (slug: String, payload: CreateMomentRequest) -> String = { _, _ -> "mom_1" }
    var onUpdateMoment: suspend (slug: String, momentId: String, payload: UpdateMomentRequest) -> Unit =
        { _, _, _ -> }
    var onDeleteMoment: suspend (slug: String, momentId: String) -> Unit = { _, _ -> }
    var onUploadMedia: suspend (slug: String, width: Int, height: Int) -> MediaDTO = { slug, width, height ->
        MediaDTO(
            id = "med_1",
            url = "/api/spaces/$slug/media/med_1",
            thumbUrl = "/api/spaces/$slug/media/med_1?variant=thumb",
            mimeType = "image/jpeg",
            width = width,
            height = height,
            sortOrder = 0,
        )
    }
    var onDeleteUnboundMedia: suspend (slug: String, mediaId: String) -> Unit = { _, _ -> }
    var onCreateTrip: suspend (slug: String, payload: CreateTripRequest) -> CreateTripResponse =
        { _, _ -> CreateTripResponse(id = "trp_1", slug = "trip-1") }
    var onUpdateTrip: suspend (slug: String, tripId: String, payload: UpdateTripRequest) -> Unit = { _, _, _ -> }
    var onDeleteTrip: suspend (slug: String, tripId: String) -> Unit = { _, _ -> }
    var onSyncRoutes: suspend (slug: String) -> RouteSyncResponse = { RouteSyncResponse(fetched = 0, failed = 0) }

    val calls = mutableListOf<String>()
    val requestedSlugs = mutableListOf<String>()

    override fun setToken(token: String?) {
        this.token = token?.takeIf { it.isNotEmpty() }
    }

    override fun setUnauthorizedHandler(handler: (suspend () -> Unit)?) {
        installedUnauthorizedHandler = handler
    }

    override suspend fun me(): AuthMeResponse {
        calls += "me"
        return onMe()
    }

    override suspend fun login(email: String, password: String): AuthSessionResponse {
        calls += "login"
        return onLogin()
    }

    override suspend fun register(
        email: String,
        name: String,
        password: String,
        inviteCode: String?,
    ): AuthSessionResponse {
        calls += "register"
        return onRegister()
    }

    override suspend fun logout() {
        calls += "logout"
    }

    override suspend fun previewInvite(code: String): InvitePreviewDTO {
        calls += "previewInvite"
        return onPreviewInvite()
    }

    override suspend fun acceptInvite(code: String): AcceptInviteResponse {
        calls += "acceptInvite"
        return onAcceptInvite()
    }

    override suspend fun listSpaces(): List<SpaceDTO> {
        calls += "listSpaces"
        return onSpaces()
    }

    override suspend fun getSnapshot(slug: String): SpaceSnapshotDTO {
        calls += "snapshot:$slug"
        requestedSlugs += slug
        return onSnapshot(slug)
    }

    override suspend fun createSpace(name: String, description: String): CreateSpaceResponse {
        calls += "createSpace:$name"
        return onCreateSpace(name, description)
    }

    override suspend fun updateSpace(slug: String, payload: UpdateSpaceRequest): List<SpaceDTO> {
        calls += "updateSpace:$slug"
        return onUpdateSpace(slug, payload)
    }

    override suspend fun listInvites(slug: String): List<SpaceInviteDTO> {
        calls += "listInvites:$slug"
        return onListInvites(slug)
    }

    override suspend fun createInvite(slug: String, role: String, maxUses: Int?, expiresInDays: Int?): SpaceInviteDTO {
        calls += "createInvite:$slug"
        return onCreateInvite(slug, role, maxUses, expiresInDays)
    }

    override suspend fun deleteInvite(slug: String, inviteId: String) {
        calls += "deleteInvite:$slug:$inviteId"
        onDeleteInvite(slug, inviteId)
    }

    override suspend fun removeMember(slug: String, userId: String) {
        calls += "removeMember:$slug:$userId"
        onRemoveMember(slug, userId)
    }

    override suspend fun seedDemo(slug: String): SeedDemoResponse {
        calls += "seedDemo:$slug"
        return onSeedDemo(slug)
    }

    override suspend fun createBill(slug: String, payload: CreateBillRequest): String {
        calls += "createBill:$slug"
        return onCreateBill(slug, payload)
    }

    override suspend fun deleteBill(slug: String, billId: String) {
        calls += "deleteBill:$slug:$billId"
        onDeleteBill(slug, billId)
    }

    override suspend fun createPlace(slug: String, payload: CreatePlaceRequest): PlaceDTO {
        calls += "createPlace:$slug"
        return onCreatePlace(slug, payload)
    }

    override suspend fun deletePlace(slug: String, placeId: String) {
        calls += "deletePlace:$slug:$placeId"
        onDeletePlace(slug, placeId)
    }

    override suspend fun createMoment(slug: String, payload: CreateMomentRequest): String {
        calls += "createMoment:$slug"
        return onCreateMoment(slug, payload)
    }

    override suspend fun updateMoment(slug: String, momentId: String, payload: UpdateMomentRequest) {
        calls += "updateMoment:$slug:$momentId"
        onUpdateMoment(slug, momentId, payload)
    }

    override suspend fun deleteMoment(slug: String, momentId: String) {
        calls += "deleteMoment:$slug:$momentId"
        onDeleteMoment(slug, momentId)
    }

    override suspend fun uploadMedia(
        slug: String,
        mainBytes: ByteArray,
        thumbBytes: ByteArray?,
        width: Int,
        height: Int,
        mainMimeType: String,
        thumbMimeType: String,
    ): MediaDTO {
        calls += "uploadMedia:$slug"
        return onUploadMedia(slug, width, height)
    }

    override suspend fun deleteUnboundMedia(slug: String, mediaId: String) {
        calls += "deleteUnboundMedia:$slug:$mediaId"
        onDeleteUnboundMedia(slug, mediaId)
    }

    override suspend fun createTrip(slug: String, payload: CreateTripRequest): CreateTripResponse {
        calls += "createTrip:$slug"
        return onCreateTrip(slug, payload)
    }

    override suspend fun updateTrip(slug: String, tripId: String, payload: UpdateTripRequest) {
        calls += "updateTrip:$slug:$tripId"
        onUpdateTrip(slug, tripId, payload)
    }

    override suspend fun deleteTrip(slug: String, tripId: String) {
        calls += "deleteTrip:$slug:$tripId"
        onDeleteTrip(slug, tripId)
    }

    override suspend fun syncRoutes(slug: String): RouteSyncResponse {
        calls += "syncRoutes:$slug"
        return onSyncRoutes(slug)
    }
}
