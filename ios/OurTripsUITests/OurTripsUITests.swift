import XCTest

@MainActor
final class OurTripsUITests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    private func launchApp(extraArguments: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-UITesting", "-AppleLanguages", "(zh-Hans)", "-AppleLocale", "zh_CN"] + extraArguments
        app.launch()
        return app
    }

    @discardableResult
    private func waitUntilHittable(_ element: XCUIElement, timeout: TimeInterval = 5) -> Bool {
        let predicate = NSPredicate(format: "exists == true AND hittable == true")
        let exp = XCTNSPredicateExpectation(predicate: predicate, object: element)
        return XCTWaiter.wait(for: [exp], timeout: timeout) == .completed
    }

    /// iOS 26 Liquid Glass `UITabBar` exposes duplicate accessibility button layers (base + glass lens),
    /// so always select `.firstMatch` when asserting or tapping a tab bar item.
    private func tabButton(_ label: String, in app: XCUIApplication) -> XCUIElement {
        app.tabBars.buttons[label].firstMatch
    }

    private func tapTab(_ label: String, in app: XCUIApplication, timeout: TimeInterval = 6) {
        let button = tabButton(label, in: app)
        XCTAssertTrue(waitUntilHittable(button, timeout: timeout), "Expected tab bar button '\(label)' to be hittable")
        button.tap()
    }

    // MARK: - 1. Auth Login Flow

    func testAuthLoginFlow() {
        let app = launchApp(extraArguments: ["-UITestLoggedOut"])

        let emailField = app.textFields["auth.emailField"]
        XCTAssertTrue(emailField.waitForExistence(timeout: 8), "Expected AuthGate email field when logged out")
        XCTAssertFalse(app.buttons.matching(NSPredicate(format: "label BEGINSWITH '服务器：'")).firstMatch.exists)
        XCTAssertFalse(app.textFields["服务器地址"].exists)
        emailField.tap()
        emailField.typeText("aming@example.com")

        let passwordField = app.secureTextFields["auth.passwordField"]
        XCTAssertTrue(passwordField.exists)
        passwordField.tap()
        passwordField.typeText("password123")

        let submitButton = app.buttons["auth.submitButton"]
        XCTAssertTrue(submitButton.isEnabled)
        submitButton.tap()

        // After login, Map tab and space switcher should appear
        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["spaceSwitcher.menu"].waitForExistence(timeout: 5))
    }

    // MARK: - 2. Map Detail Sheet -> Nested Lightbox (Zoom/Pan/Swipe) & Nested Moment Editor

    func testMapDetailSheetNestedLightboxAndEditor() {
        let app = launchApp()

        let pin = app.buttons["map.pin.p-westlake"]
        XCTAssertTrue(pin.waitForExistence(timeout: 10), "Expected 西湖断桥 pin on map")
        pin.tap()

        // Place detail sheet should open
        XCTAssertTrue(app.staticTexts["西湖断桥"].waitForExistence(timeout: 6))

        // Open nested MomentEditorSheet directly from PlaceDetailView inside Map detail sheet
        let recordHereButton = app.buttons["在此记一笔"]
        XCTAssertTrue(waitUntilHittable(recordHereButton, timeout: 6))
        recordHereButton.tap()

        XCTAssertTrue(
            app.navigationBars["记一笔"].waitForExistence(timeout: 6),
            "Expected MomentEditorSheet to present over Map detail sheet")
        app.buttons["momentEditor.cancelButton"].tap()
        XCTAssertTrue(app.staticTexts["西湖断桥"].waitForExistence(timeout: 5))

        // Open nested full-screen Photo Lightbox directly from the Map detail sheet
        let firstPhoto = app.buttons["momentPhoto.med-1"]
        XCTAssertTrue(firstPhoto.waitForExistence(timeout: 6), "Expected photo thumbnail in PlaceDetailView")
        firstPhoto.tap()

        let counter = app.staticTexts["lightbox.counter"]
        XCTAssertTrue(counter.waitForExistence(timeout: 6), "Expected Lightbox to present over Map detail sheet")
        XCTAssertEqual(counter.label, "1 / 2")

        // Swipe to second photo and verify page changes
        app.swipeLeft()
        XCTAssertTrue(app.staticTexts["2 / 2"].waitForExistence(timeout: 4))

        // Double-tap to zoom in and drag to pan, then double-tap to reset
        let centerCoord = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        centerCoord.doubleTap()
        let leftCoord = app.coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.5))
        centerCoord.press(forDuration: 0.05, thenDragTo: leftCoord)
        centerCoord.doubleTap()

        // Close Lightbox and verify PlaceDetailView is still intact underneath
        let closeLightbox = app.buttons["lightbox.closeButton"]
        XCTAssertTrue(closeLightbox.waitForExistence(timeout: 4))
        closeLightbox.tap()
        XCTAssertTrue(app.staticTexts["西湖断桥"].waitForExistence(timeout: 5))
    }

    // MARK: - 3. Cross-Timezone & Foreign-Currency Cost Preservation on Edit

    func testEditCrossTimezoneAndForeignCurrencyMomentPreservesDateAndCost() {
        let app = launchApp()

        // Open 京都鸭川 pin which contains the 2024-11-20T23:30:00-07:00 JPY moment (verdict=nil, people=nil)
        let kyotoPin = app.buttons["map.pin.p-kyoto"]
        XCTAssertTrue(kyotoPin.waitForExistence(timeout: 10), "Expected 京都鸭川 pin on map")
        kyotoPin.tap()

        XCTAssertTrue(app.staticTexts["深夜拉面店打卡"].waitForExistence(timeout: 6))
        XCTAssertTrue(app.staticTexts["2024 年 11 月 20 日"].exists)

        // Open unified overflow RecordActionMenu -> 编辑记录
        let menuBtn = app.buttons["recordAction.menu"].firstMatch
        XCTAssertTrue(menuBtn.waitForExistence(timeout: 5))
        menuBtn.tap()

        let editAction = app.buttons["编辑记录"]
        XCTAssertTrue(editAction.waitForExistence(timeout: 4))
        editAction.tap()

        XCTAssertTrue(app.navigationBars["编辑旅行记录"].waitForExistence(timeout: 6))

        // Verify original people field is empty (NOT defaulted to "2")
        let peopleField = app.textFields["momentEditor.costPeopleField"]
        if !peopleField.isHittable {
            app.swipeUp()
        }
        XCTAssertTrue(peopleField.waitForExistence(timeout: 4))
        let peopleValue = (peopleField.value as? String) ?? ""
        XCTAssertNotEqual(peopleValue, "2", "Editing moment with nil people must not fabricate '2'")

        // Scroll back up to edit ONLY text
        app.swipeDown()
        let textEditor = app.textViews["momentEditor.textEditor"]
        XCTAssertTrue(waitUntilHittable(textEditor, timeout: 5))
        textEditor.tap()
        textEditor.typeText("EDITED")

        app.buttons["momentEditor.saveButton"].tap()

        // After save, verify text updated, dateKey remained 2024-11-20, and cost stayed ¥1,800 without fabricated verdict or "/ 2人"
        let updatedText = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'EDITED'")).firstMatch
        XCTAssertTrue(updatedText.waitForExistence(timeout: 8), "Expected edited moment text to appear after saving")
        XCTAssertTrue(app.staticTexts["2024 年 11 月 20 日"].exists, "Original cross-timezone dateKey must not shift!")
        XCTAssertTrue(app.staticTexts["¥1,800"].exists, "Original JPY amount must remain intact")
        XCTAssertFalse(app.staticTexts["好吃"].exists, "Nil verdict must not be fabricated as '好吃'")
        XCTAssertFalse(app.staticTexts["¥1,800 / 2人"].exists, "Nil people must not be fabricated as '/ 2人'")
    }

    // MARK: - 4. Map Coordinate Picking Draft Restoration

    func testCreateMomentWithMapCoordinatePicking() {
        let app = launchApp()

        let newMomentBtn = app.buttons["map.newMomentButton"]
        XCTAssertTrue(newMomentBtn.waitForExistence(timeout: 10))
        newMomentBtn.tap()

        XCTAssertTrue(app.navigationBars["记一笔"].waitForExistence(timeout: 6))

        let textEditor = app.textViews["momentEditor.textEditor"]
        XCTAssertTrue(textEditor.waitForExistence(timeout: 4))
        textEditor.tap()
        textEditor.typeText("地图选点记录测试")

        // Enable inline new place creation
        let createPlaceToggle = app.switches["momentEditor.createPlaceToggle"]
        if !createPlaceToggle.isHittable {
            app.swipeUp()
        }
        XCTAssertTrue(createPlaceToggle.waitForExistence(timeout: 4))
        createPlaceToggle.switches.firstMatch.tap()

        let placeNameField = app.textFields["momentEditor.newPlaceNameField"]
        XCTAssertTrue(placeNameField.waitForExistence(timeout: 4))
        placeNameField.tap()
        placeNameField.typeText("测试观景台")

        // Suspend draft to pick coordinate on map
        let pickBtn = app.buttons["momentEditor.pickCoordinateButton"]
        if !pickBtn.isHittable {
            app.swipeUp()
        }
        XCTAssertTrue(pickBtn.waitForExistence(timeout: 4))
        pickBtn.tap()

        // Coordinate pick banner should appear on Map
        XCTAssertTrue(app.staticTexts["轻点地图任意位置选取坐标"].waitForExistence(timeout: 6))

        // Tap center of map to pick a coordinate
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()

        // MomentEditorSheet should restore with draft text & populated coordinates
        XCTAssertTrue(app.navigationBars["记一笔"].waitForExistence(timeout: 6))
        let latField = app.textFields["momentEditor.newPlaceLatField"]
        if !latField.isHittable {
            app.swipeUp()
        }
        XCTAssertTrue(latField.waitForExistence(timeout: 4))
        let latValue = (latField.value as? String) ?? ""
        XCTAssertTrue(Double(latValue) != nil, "Picked latitude should be populated, got: \(latValue)")

        // Save the created moment + place
        app.buttons["momentEditor.saveButton"].tap()
        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 8))
    }

    // MARK: - 5. Space Switch Resets Tab Filters & Shows Multi-Currency Org Contributions

    func testSpaceSwitchResetsTabFiltersAndShowsPerCurrencyContributions() {
        let app = launchApp()

        // Switch to Trips tab and filter by 2024
        tapTab("旅程", in: app)
        XCTAssertTrue(app.staticTexts["杭州春游"].waitForExistence(timeout: 6))

        let filter2024 = app.buttons["yearFilter.2024"]
        XCTAssertTrue(filter2024.waitForExistence(timeout: 5))
        filter2024.tap()
        XCTAssertTrue(app.staticTexts["京都赏枫"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.staticTexts["杭州春游"].exists)

        // Switch space to 一家人的旅途 (which only has 2026 data)
        let switcher = app.buttons["spaceSwitcher.menu"]
        XCTAssertTrue(switcher.waitForExistence(timeout: 5))
        switcher.tap()

        let familySpaceBtn = app.buttons.matching(NSPredicate(format: "label CONTAINS '一家人的旅途'")).firstMatch
        XCTAssertTrue(familySpaceBtn.waitForExistence(timeout: 5))
        familySpaceBtn.tap()

        // Trips tab must reset 2024 filter and display 2026 trip 厦门五一 (NOT empty state!)
        XCTAssertTrue(app.staticTexts["厦门五一"].waitForExistence(timeout: 8))

        // Switch to Review tab and verify organization member contributions keep CNY and USD separate
        tapTab("回顾", in: app)
        XCTAssertTrue(app.staticTexts["一家人的旅途 · 2 人共建"].waitForExistence(timeout: 6))

        // Scroll down to 同行贡献
        for _ in 0..<4 {
            if app.staticTexts["同行贡献"].exists { break }
            app.swipeUp()
        }
        XCTAssertTrue(app.staticTexts["同行贡献"].waitForExistence(timeout: 5))
        // 阿明 has 200 CNY + 100 USD -> must display ¥200 and $100 separately, never ¥300!
        XCTAssertTrue(app.staticTexts["¥200"].waitForExistence(timeout: 4))
        XCTAssertTrue(app.staticTexts["$100"].exists)
        XCTAssertFalse(app.staticTexts["¥300"].exists)
    }

    // MARK: - 6. Space Switch Failure Isolates Old Snapshot & Disables Writes

    func testFailedSpaceSwitchClearsOldSnapshotAndShowsRetry() {
        let app = launchApp(extraArguments: ["-UITestFailSpaceB"])

        XCTAssertTrue(app.buttons["map.pin.p-westlake"].waitForExistence(timeout: 10))

        // Switch to Space B which is configured to fail HTTP 500
        app.buttons["spaceSwitcher.menu"].tap()
        let familySpaceBtn = app.buttons.matching(NSPredicate(format: "label CONTAINS '一家人的旅途'")).firstMatch
        XCTAssertTrue(familySpaceBtn.waitForExistence(timeout: 5))
        familySpaceBtn.tap()

        // Space A pin must be gone immediately, error placeholder must show, and write button disabled
        XCTAssertTrue(app.staticTexts["空间数据加载失败"].waitForExistence(timeout: 8))
        XCTAssertFalse(
            app.buttons["map.pin.p-westlake"].exists, "Stale Space A pins must not remain visible under Space B")
        XCTAssertFalse(
            app.buttons["map.newMomentButton"].isEnabled,
            "Write button must be disabled when active space failed to load")
    }

    // MARK: - 7. Calendar Bill-Only Year Picker & Editorial Bill Card

    func testCalendarIncludesBillOnlyYearInMonthPicker() {
        let app = launchApp()

        tapTab("日历", in: app, timeout: 10)
        XCTAssertTrue(app.buttons["calendar.monthPickerButton"].waitForExistence(timeout: 8))

        // Current latest month (2026-04) shows full-width EditorialBillCard for 高铁二等座
        for _ in 0..<2 {
            if app.staticTexts["高铁二等座"].exists { break }
            app.swipeUp()
        }
        XCTAssertTrue(app.staticTexts["高铁二等座"].waitForExistence(timeout: 5))
        app.swipeDown()

        // Open month picker and verify bill-only year 2022 is selectable
        app.buttons["calendar.monthPickerButton"].tap()
        XCTAssertTrue(app.navigationBars["选择月份"].waitForExistence(timeout: 5))

        let pickerScroll = app.scrollViews["calendar.monthPickerScroll"]
        XCTAssertTrue(pickerScroll.waitForExistence(timeout: 4))
        for _ in 0..<4 {
            if app.staticTexts["2022 年"].exists { break }
            pickerScroll.swipeUp()
        }
        XCTAssertTrue(
            app.staticTexts["2022 年"].waitForExistence(timeout: 5),
            "Bill-only year 2022 must appear in Calendar month picker")
    }

    // MARK: - 8. Review CNY+RMB Aggregation, Interactive Food Menu & Long-Image Export

    func testReviewSpendingAggregationFoodMenuAndLongImageExport() {
        let app = launchApp()

        tapTab("回顾", in: app, timeout: 10)

        // 268 CNY + 100 RMB + 88 CNY (2022) = 456 CNY; 50 USD separate; 1800 JPY separate
        XCTAssertTrue(app.staticTexts["456"].waitForExistence(timeout: 8), "Expected CNY + RMB merged total (456)")
        XCTAssertTrue(app.staticTexts["$50"].exists, "Expected USD total preserved separately")

        // Trigger full long-image export while toolbar is cleanly visible & hittable
        let exportBtn = app.navigationBars.buttons["review.exportButton"].firstMatch
        XCTAssertTrue(waitUntilHittable(exportBtn, timeout: 6), "Expected export button in Review navigation bar")
        exportBtn.tap()

        // UIActivityViewController presents a system share sheet (verify navigation bar / close / activity list appears)
        let shareClose = app.buttons["Close"].firstMatch
        let shareDone = app.buttons["关闭"].firstMatch
        let shareCancel = app.buttons["取消"].firstMatch
        let activityList = app.otherElements["ActivityListView"].firstMatch
        let shareAppeared =
            shareClose.waitForExistence(timeout: 10)
            || shareDone.waitForExistence(timeout: 2)
            || shareCancel.waitForExistence(timeout: 2)
            || activityList.waitForExistence(timeout: 2)
        XCTAssertTrue(shareAppeared, "Expected share sheet after exporting full review long image")

        if shareClose.exists {
            shareClose.tap()
        } else if shareDone.exists {
            shareDone.tap()
        } else if shareCancel.exists {
            shareCancel.tap()
        } else {
            app.swipeDown()
        }

        // Scroll to food menu and tap an item with photos -> opens Lightbox
        let foodRow = app.buttons["review.foodItem.m-westlake"]
        for _ in 0..<8 {
            if foodRow.exists && foodRow.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(waitUntilHittable(foodRow, timeout: 5), "Expected interactive food menu row")
        foodRow.tap()

        XCTAssertTrue(
            app.buttons["lightbox.closeButton"].waitForExistence(timeout: 6),
            "Tapping photo food menu item should open Lightbox")
        app.buttons["lightbox.closeButton"].tap()
    }

    // MARK: - 9. Unified 401 Session Expiry Handling from Bill Editor

    func testUnauthorized401FromBillEditorLogsOutGlobally() {
        let app = launchApp(extraArguments: ["-UITestExpireOnSave"])

        tapTab("旅程", in: app, timeout: 10)
        let tripCard = app.staticTexts["杭州春游"]
        XCTAssertTrue(tripCard.waitForExistence(timeout: 8))
        tripCard.tap()

        let addBillBtn = app.buttons["记花销"]
        XCTAssertTrue(addBillBtn.waitForExistence(timeout: 6))
        addBillBtn.tap()

        let amountField = app.textFields["billEditor.amountField"]
        XCTAssertTrue(amountField.waitForExistence(timeout: 5))
        amountField.tap()
        amountField.typeText("66")

        app.buttons["billEditor.saveButton"].tap()

        // 401 from BillEditorSheet must automatically log out and return to AuthGateView
        XCTAssertTrue(
            app.textFields["auth.emailField"].waitForExistence(timeout: 10),
            "401 from BillEditorSheet should dismiss sheet and return to AuthGateView")
    }

    // MARK: - 10. English System Language Adaptation & Calendar Toolbar Verification

    func testEnglishLocalizationAdaptsTabsAndCalendar() {
        let app = XCUIApplication()
        app.launchArguments = ["-UITesting", "-AppleLanguages", "(en)", "-AppleLocale", "en_US"]
        app.launch()

        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 10))
        XCTAssertTrue(tabButton("Map", in: app).exists)
        XCTAssertTrue(tabButton("Trips", in: app).exists)
        XCTAssertTrue(tabButton("Calendar", in: app).exists)
        XCTAssertTrue(tabButton("Review", in: app).exists)

        tapTab("Calendar", in: app)
        XCTAssertTrue(app.navigationBars["Calendar"].waitForExistence(timeout: 6))
        XCTAssertTrue(app.buttons["Month"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Feed"].exists)

        let calShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        calShot.name = "calendar_en"
        calShot.lifetime = .keepAlways
        add(calShot)

        tapTab("Review", in: app)
        XCTAssertTrue(app.navigationBars["Review"].waitForExistence(timeout: 6))
        XCTAssertTrue(app.buttons["yearFilter.Life"].waitForExistence(timeout: 5))

        let revShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        revShot.name = "review_en"
        revShot.lifetime = .keepAlways
        add(revShot)
    }

    // MARK: - 11. Trip Playback (Intro -> Day -> Stop -> Summary -> Story Stage Mode)

    func testTripPlaybackIntroDayStopSummaryAndStageMode() {
        let app = launchApp()

        // Wait for initial map load, then navigate to Trips tab and open 杭州春游
        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 10))
        let tripsTab = tabButton("旅程", in: app)
        XCTAssertTrue(waitUntilHittable(tripsTab, timeout: 6))
        tripsTab.tap()
        let tripCard = app.staticTexts["杭州春游"]
        if !tripCard.waitForExistence(timeout: 4) {
            tripsTab.tap()
        }
        XCTAssertTrue(tripCard.waitForExistence(timeout: 8))
        tripCard.tap()

        // Start playback from TripDetailView
        let playBtn = app.buttons["tripDetail.playbackButton"]
        XCTAssertTrue(playBtn.waitForExistence(timeout: 6))
        playBtn.tap()

        // Verify Playback card appears and pause immediately for deterministic stepping
        XCTAssertTrue(app.otherElements["playback.card"].waitForExistence(timeout: 6))
        let playPauseBtn = app.buttons["playback.playPauseButton"]
        XCTAssertTrue(playPauseBtn.waitForExistence(timeout: 4))
        if app.staticTexts["暂停"].exists {
            playPauseBtn.tap()
        }

        // Rewind to slide 0 (Intro) in case autoplay advanced while simulator settled
        let prevBtn = app.buttons["playback.prevButton"]
        for _ in 0..<5 where prevBtn.exists && prevBtn.isEnabled {
            prevBtn.tap()
        }
        XCTAssertTrue(app.staticTexts["旅程回放"].waitForExistence(timeout: 4))

        let introShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        introShot.name = "playback_intro"
        introShot.lifetime = .keepAlways
        add(introShot)

        // Step Intro -> Day 1 Opener -> Stop 1 (西湖断桥) -> Summary
        let nextBtn = app.buttons["playback.nextButton"]
        XCTAssertTrue(nextBtn.waitForExistence(timeout: 4))
        nextBtn.tap()  // Day 1 opener
        XCTAssertTrue(app.staticTexts["4 月 10 日"].waitForExistence(timeout: 4))

        let dayShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        dayShot.name = "playback_day"
        dayShot.lifetime = .keepAlways
        add(dayShot)

        nextBtn.tap()  // Stop 1 (西湖断桥)
        XCTAssertTrue(app.staticTexts["西湖断桥"].waitForExistence(timeout: 4))
        XCTAssertTrue(app.staticTexts["1 / 2"].waitForExistence(timeout: 4))

        let stopShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        stopShot.name = "playback_stop"
        stopShot.lifetime = .keepAlways
        add(stopShot)

        // Toggle speed 1× -> 1.5× (resetting back to 1× at end so UserDefaults stays clean)
        let speedBtn = app.buttons["playback.speedButton"]
        XCTAssertTrue(speedBtn.waitForExistence(timeout: 4))
        let initialSpeed = (speedBtn.value as? String) ?? ""
        speedBtn.tap()
        let nextSpeed = (speedBtn.value as? String) ?? ""
        XCTAssertNotEqual(nextSpeed, initialSpeed, "Speed button value should cycle on tap")

        // Enter Full-Screen Story Presentation Mode ("沉浸放映") on Stop 1 to verify Polaroid Stage
        let stageBtn = app.buttons["playback.stageButton"]
        XCTAssertTrue(stageBtn.waitForExistence(timeout: 4))
        stageBtn.tap()
        XCTAssertTrue(app.otherElements["playback.stageOverlay"].waitForExistence(timeout: 5))

        let stageShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        stageShot.name = "playback_stage_polaroid"
        stageShot.lifetime = .keepAlways
        add(stageShot)

        // Exit Stage Mode back to standard Playback Card
        let exitStageBtn = app.buttons["playback.exitStageButton"]
        XCTAssertTrue(exitStageBtn.waitForExistence(timeout: 5))
        exitStageBtn.tap()
        XCTAssertTrue(app.otherElements["playback.card"].waitForExistence(timeout: 5))

        nextBtn.tap()  // Summary
        XCTAssertTrue(app.staticTexts["旅程回顾"].waitForExistence(timeout: 4))
        XCTAssertTrue(app.buttons["playback.replayButton"].waitForExistence(timeout: 4))

        let summaryShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        summaryShot.name = "playback_summary"
        summaryShot.lifetime = .keepAlways
        add(summaryShot)

        // Collapse and re-expand playback card
        let collapseBtn = app.buttons["playback.collapseButton"]
        XCTAssertTrue(collapseBtn.waitForExistence(timeout: 4))
        collapseBtn.tap()
        XCTAssertTrue(app.otherElements["playback.miniBar"].waitForExistence(timeout: 4))

        let miniShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        miniShot.name = "playback_mini"
        miniShot.lifetime = .keepAlways
        add(miniShot)

        collapseBtn.tap()
        XCTAssertTrue(app.otherElements["playback.card"].waitForExistence(timeout: 4))

        // Close playback and verify Map chrome returns
        let closeBtn = app.buttons["playback.closeButton"]
        XCTAssertTrue(closeBtn.waitForExistence(timeout: 4))
        closeBtn.tap()
        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 6))
    }

    // MARK: - 12. Trip Playback Native MP4 Video Export & Chapters

    func testTripPlaybackVideoExportGeneratesMP4AndChapters() {
        let app = launchApp()

        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 10))
        let tripsTab = tabButton("旅程", in: app)
        XCTAssertTrue(waitUntilHittable(tripsTab, timeout: 6))
        tripsTab.tap()
        let tripCard = app.staticTexts["杭州春游"]
        XCTAssertTrue(tripCard.waitForExistence(timeout: 8))
        tripCard.tap()

        let playBtn = app.buttons["tripDetail.playbackButton"]
        XCTAssertTrue(playBtn.waitForExistence(timeout: 6))
        playBtn.tap()

        let exportBtn = app.buttons["playback.exportVideoButton"]
        XCTAssertTrue(exportBtn.waitForExistence(timeout: 6), "Expected video export button in playback dock")
        exportBtn.tap()

        XCTAssertTrue(app.navigationBars["导出回放视频"].waitForExistence(timeout: 6))

        // Toggle landscape then back to portrait
        let landscapeBtn = app.buttons["videoExport.ratio.landscape"]
        XCTAssertTrue(landscapeBtn.waitForExistence(timeout: 4))
        landscapeBtn.tap()
        let portraitBtn = app.buttons["videoExport.ratio.portrait"]
        portraitBtn.tap()

        // Enable 3D Flyover for video export
        let flyoverToggle = app.switches["videoExport.flyoverToggle"]
        XCTAssertTrue(flyoverToggle.waitForExistence(timeout: 4), "Expected 3D Flyover toggle in video export sheet")
        if (flyoverToggle.value as? String) != "1" {
            flyoverToggle.tap()
        }

        // Start native AVAssetWriter MP4 export
        let startBtn = app.buttons["videoExport.startButton"]
        if !startBtn.isHittable {
            app.swipeUp()
        }
        XCTAssertTrue(waitUntilHittable(startBtn, timeout: 4))
        startBtn.tap()

        // Wait for rendered video preview + Save/Share/Chapters controls
        XCTAssertTrue(
            app.buttons["videoExport.saveToPhotosButton"].waitForExistence(timeout: 45),
            "Expected rendered MP4 result with Save to Photos button")
        XCTAssertTrue(app.buttons["videoExport.shareButton"].exists)
        XCTAssertTrue(app.buttons["videoExport.copyChaptersButton"].exists)
    }

    // MARK: - 13. Invite Deep Link (Logged-Out AuthGate Pre-fill & Preview)

    func testInviteDeepLinkLoggedOutPrefillsAndPreviewsInvite() {
        let app = launchApp(extraArguments: ["-UITestLoggedOut", "-UITestOpenURL", "ourtrips://invite/ROAD2026"])

        let inviteField = app.textFields["auth.inviteCodeField"]
        XCTAssertTrue(
            inviteField.waitForExistence(timeout: 8), "Expected AuthGate to expand invite field automatically")
        XCTAssertEqual((inviteField.value as? String) ?? "", "ROAD2026")
        XCTAssertTrue(
            app.staticTexts["受邀加入「川西自驾小队」"].waitForExistence(timeout: 8),
            "Expected invite banner to preview organization space")
    }

    // MARK: - 14. Invite Deep Link (Logged-In Confirmation Sheet & Join)

    func testInviteDeepLinkLoggedInPresentsConfirmationAndJoinsSpace() {
        let app = launchApp(extraArguments: ["-UITestOpenURL", "https://uitest.ourtrips.local/invite/ROAD2026"])

        XCTAssertTrue(
            app.navigationBars["受邀加入空间"].waitForExistence(timeout: 10),
            "Expected InviteArrivalSheet when logged-in user opens invite link")
        XCTAssertTrue(app.staticTexts["川西自驾小队"].waitForExistence(timeout: 6))

        let acceptBtn = app.buttons["inviteSheet.acceptButton"]
        XCTAssertTrue(waitUntilHittable(acceptBtn, timeout: 6))
        acceptBtn.tap()

        // After accepting, switcher should reflect the newly joined space
        let switcher = app.buttons["spaceSwitcher.menu"]
        XCTAssertTrue(switcher.waitForExistence(timeout: 8))
        XCTAssertTrue(app.staticTexts["川西自驾小队"].waitForExistence(timeout: 8))
    }

    func testAccountSettingsHideServerConfigurationAndAllowLogout() {
        let app = launchApp()
        let switcher = app.descendants(matching: .any).matching(identifier: "spaceSwitcher.menu").firstMatch
        XCTAssertTrue(waitUntilHittable(switcher, timeout: 10))
        switcher.tap()
        let createOrganization = app.buttons["新建组织空间"]
        XCTAssertTrue(waitUntilHittable(createOrganization, timeout: 8))
        createOrganization.tap()

        XCTAssertTrue(app.navigationBars["空间与设置"].waitForExistence(timeout: 5))
        let logout = app.buttons["退出登录"]
        app.swipeUp()
        XCTAssertTrue(logout.waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["当前账号"].exists)
        XCTAssertFalse(app.textFields["服务器地址"].exists)
        XCTAssertFalse(app.staticTexts["服务器与账号"].exists)
        XCTAssertFalse(app.buttons["切换"].exists)
        logout.tap()
        XCTAssertTrue(app.textFields["auth.emailField"].waitForExistence(timeout: 8))
    }

    private func openAppUpdates(in app: XCUIApplication) {
        let switcher = app.descendants(matching: .any).matching(identifier: "spaceSwitcher.menu").firstMatch
        XCTAssertTrue(waitUntilHittable(switcher, timeout: 10))
        switcher.tap()
        let createOrganization = app.buttons["新建组织空间"]
        XCTAssertTrue(waitUntilHittable(createOrganization, timeout: 8))
        createOrganization.tap()
        XCTAssertTrue(app.navigationBars["空间与设置"].waitForExistence(timeout: 5))
        app.swipeUp()
        let updates = app.buttons["appUpdates.settingsLink"]
        XCTAssertTrue(waitUntilHittable(updates))
        updates.tap()
        XCTAssertTrue(app.buttons["appUpdates.checkButton"].waitForExistence(timeout: 5))
    }

    func testManualUpdateCheckFallsBackToGitHubAndCanRecheckSkippedVersion() {
        let app = launchApp(extraArguments: ["-UITestUpdateScenario", "fallback"])
        openAppUpdates(in: app)
        app.buttons["appUpdates.checkButton"].tap()
        XCTAssertTrue(app.staticTexts["GitHub fallback release notes"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["appUpdates.downloadButton"].exists)
        app.swipeUp()
        let skip = app.buttons["跳过此版本"]
        XCTAssertTrue(waitUntilHittable(skip))
        skip.tap()
        let available = app.buttons["appUpdates.availableButton"]
        XCTAssertTrue(waitUntilHittable(available))
        available.tap()
        XCTAssertTrue(app.staticTexts["GitHub fallback release notes"].waitForExistence(timeout: 5))
        let later = app.buttons["稍后"]
        XCTAssertTrue(waitUntilHittable(later))
        later.tap()
        let check = app.buttons["appUpdates.checkButton"]
        XCTAssertTrue(waitUntilHittable(check))
        check.tap()
        XCTAssertTrue(app.staticTexts["GitHub fallback release notes"].waitForExistence(timeout: 5))
    }

    func testManualUpdateCheckReportsBothSourcesFailing() {
        let app = launchApp(extraArguments: ["-UITestUpdateScenario", "failed"])
        openAppUpdates(in: app)
        app.buttons["appUpdates.checkButton"].tap()
        let error = app.staticTexts["appUpdates.error"]
        XCTAssertTrue(error.waitForExistence(timeout: 5))
        XCTAssertTrue(error.label.contains("更新服务"))
        XCTAssertTrue(error.label.contains("GitHub"))
        XCTAssertFalse(app.staticTexts["当前已是最新版本"].exists)
        XCTAssertFalse(app.buttons["appUpdates.downloadButton"].exists)
    }

    func testManualUpdateCheckFallsBackWhenServiceReturnsInvalidRelease() {
        let app = launchApp(extraArguments: ["-UITestUpdateScenario", "invalid-primary"])
        openAppUpdates(in: app)
        app.buttons["appUpdates.checkButton"].tap()
        XCTAssertTrue(app.staticTexts["GitHub fallback release notes"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["appUpdates.downloadButton"].exists)
    }

    func testManualUpdateCheckRecognizesCurrentVersionWithTagPrefix() {
        let app = launchApp(extraArguments: ["-UITestUpdateScenario", "current"])
        openAppUpdates(in: app)
        app.buttons["appUpdates.checkButton"].tap()
        XCTAssertTrue(app.staticTexts["当前已是最新版本"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["appUpdates.downloadButton"].exists)
    }

    func testInviteFromAnotherBackendIsRejected() {
        let app = launchApp(extraArguments: ["-UITestOpenURL", "https://other.example.com/invite/ROAD2026"])
        XCTAssertTrue(app.buttons["map.newMomentButton"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.navigationBars["受邀加入空间"].exists)
        XCTAssertFalse(app.buttons["inviteSheet.acceptButton"].exists)
    }

    func testCustomSchemeCannotSwitchBackend() {
        let app = launchApp(extraArguments: [
            "-UITestLoggedOut", "-UITestOpenURL",
            "ourtrips://invite/ROAD2026?origin=https%3A%2F%2Fother.example.com",
        ])
        XCTAssertTrue(app.textFields["auth.emailField"].waitForExistence(timeout: 8))
        XCTAssertFalse(app.textFields["auth.inviteCodeField"].exists)
        XCTAssertFalse(app.staticTexts["受邀加入「川西自驾小队」"].exists)
    }

    func testLegacyInviteForConfiguredBackendStillWorks() {
        let app = launchApp(extraArguments: [
            "-UITestLoggedOut", "-UITestOpenURL",
            "ourtrips://invite/ROAD2026?origin=https%3A%2F%2Fuitest.ourtrips.local%3A443%2F",
        ])
        let inviteField = app.textFields["auth.inviteCodeField"]
        XCTAssertTrue(inviteField.waitForExistence(timeout: 8))
        XCTAssertEqual(inviteField.value as? String, "ROAD2026")
        XCTAssertTrue(app.staticTexts["受邀加入「川西自驾小队」"].waitForExistence(timeout: 8))
    }
}
