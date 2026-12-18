# Buried Brood — физика, продвинутое извлечение и articulated руки

Minecraft **26.3**, Forge **26.3-66.1.12**, версия мода **1.0.0** не менялись.

## Изменённые и добавленные файлы

- `build.gradle` — корректное включение скомпилированных классов в JAR; тестовые ресурсы не входят в релизный JAR.
- `README.md`, `CHANGES.md` — документация, конфигурация, проверки и список изменений.
- `src/main/java/dev/buriedbrood/ImpactPhysics.java`, `ImpactGeometry.java`, `WeaponCollision.java` — сила, дробление/пробитие, материалы, угол, точная геометрия поверхности, свободное пространство и последовательный обход луча.
- `src/main/java/dev/buriedbrood/PendingMelee.java` — подтверждённая сервером атака, снимок оружия, продолжение после дробления/пробития и защита от повторного удаления предмета.
- `src/main/java/dev/buriedbrood/BlockEmbedded.java`, `BlockEmbeds.java` — блоковые предметы, стабильные ID, измерение, `SavedData` и снимки без повторной анимации.
- `src/main/java/dev/buriedbrood/ExtractionProfile.java`, `ExtractionAnimation.java`, `ExtractionManager.java`, `PhysicsSync.java`, `PhysicsClient.java` — контекст глубины/оружия/материала, состояния захвата/упора/срыва/восстановления/успеха, общий серверный прогресс, синхронизация и первое/третье лицо.
- `src/main/java/dev/buriedbrood/ArmRig.java`, `HandRig.java`, `HandMotion.java`, `GripProfile.java`, `InteractionViewmodel.java`, `ViewmodelPolicy.java`, `MobReaction.java`, `MobReactions.java` — локоть/кисть, пять пальцев по три сегмента, UV ближайшей кожи, профили захвата, обрезанное тело первого лица, client-only настройки и четыре реакции по анатомии.
- `src/main/java/dev/buriedbrood/EmbeddedPose.java`, `mixin/ItemStackRenderStateAccessor.java`, `mixin/ItemLayerRenderStateAccessor.java` — сокеты рукояти выводятся из фактического `ItemStackRenderState` и внешней матрицы встроенного предмета; первый план компенсирует HUD FOV и camera bob. `FINISH` переводит совпавший стек в руку, не дублируя мировую копию.
- `src/main/java/dev/buriedbrood/EmbeddedPlacement.java`, `EmbeddedLayer.java`, `EmbeddedImpact.java`, `EmbeddedAnimation.java`, `ClientState.java`, `EmbeddedSync.java` — hitbox/модель, независимые анимации, локальные точки, движение/поворот и синхронизация.
- `src/main/java/dev/buriedbrood/ServerEvents.java`, `ClientEvents.java`, `BuriedBrood.java`, `ModConfig.java` — Forge-события, регистрация каналов и оборудования, наблюдение чанков, уничтожение блоков, смерть/выход/смена измерения и отдельный клиентский конфиг.
- `src/main/java/dev/buriedbrood/EmbeddedLogic.java`, `EmbeddedState.java`, `EmbeddedItem.java`, `EmbeddedRules.java`, `ModTags.java` — атомарное хранение, извлечение, правила и совместимость с существующей механикой.
- `src/main/java/dev/buriedbrood/mixin/LevelRendererMixin.java`, `LivingEntityRendererMixin.java`, `ModelFeatureRendererMixin.java`, `ModelPartCubeMixin.java`, `EntityRendererMixin.java`, `AbstractArrowMixin.java`, `ThrownTridentMixin.java`; `src/main/resources/buriedbrood.mixins.json` — реальные точки рендера, повторное применение позы после vanilla `setupAnim`, деформация кубов и снаряды.
- `src/main/resources/data/buriedbrood/tags/entity_type/cannot_embed.json` — исключены только Ender Dragon и Wither; крупные/нестандартные сущности больше не исключаются по имени.
- `src/main/java/dev/buriedbrood/gametest/BuriedBroodGameTests.java` — прежние тесты сохранены; добавлены физика, материалы, извлечение, синхронизация, отсутствие дубликатов, сохранение на диск, глубокое извлечение, отмена финального клика, реакции и профили оружия.
- `src/main/resources/data/buriedbrood/test_instance/{large_entity_placement,crush_continues_to_ground,block_materials_and_angles,block_extraction_sync,block_persistence,sequential_collisions,extraction_materials,deep_turtle_extraction,deep_block_extraction,interrupted_deep_extraction,mob_reaction_cooldown,final_click_interruption,weapon_depth_profiles}.json` — игровые сценарии.
- `src/test/java/dev/buriedbrood/ImpactPhysicsTest.java`, `AdvancedExtractionTest.java`, `HandRigMotionTest.java`, `GripSocketTest.java` — чистые тесты дробления, пробития, материалов, углов, силы, последовательности, фаз извлечения, глубины, профилей, прогресса, реакций, захвата, UV, IK, матриц сокетов, fallback, FINISH и политики тела; прежние JUnit-тесты сохранены.

## Проверки

- Текущий этап: `build -x test` — `BUILD SUCCESSFUL`, JAR обновлён; JUnit, `runGameTestServer` и `runClient` в этом этапе не запускались. Новые JUnit-тесты добавлены исходниками, но не выполнялись.
- Предыдущая ревизия (исторический результат, не подтверждение текущего рендера): `test` **20/20 JUnit**, `runGameTestServer` **29/29 Forge GameTests**. Сценарии включали крайние глубины, 10–12 попыток, общий прогресс, позднего наблюдателя, отмену финального клика, профили оружия и реакции мобов.
- Предыдущая визуальная попытка в Xvfb: Forge-клиент и меню открылись, но игровой экран не был подтверждён; повторный запуск завершился кодом 137 во время загрузки ресурсов. В текущем этапе визуальные позы, цвет кожи, крепление к плечам, отсутствие клиппинга и видимость брони/рукавов не подтверждены.
- Приоритет ручной проверки: classic/slim и левая рука; пользовательский скин, рукава/броня; первое/третье лицо и второй наблюдатель; два захвата на рукояти; глубокая черепаха/блок, срыв/восстановление, упор ногой; финальный предмет в руке, отмена/смена цели; `interactionBody=false` и opt-in `continuousBody=true`.

## Дополнение: удержание моба и step-back

- Новые классы `MobHoldManager.java` и `ExtractionStepBack.java`; новый серверный `mixin/MobMixin.java`. Mixin применяется в конце `Mob.serverAiStep`: после AI-целей гасит собственные горизонтальные команды, останавливает активные `MOVE`-цели, кроме `MeleeAttackGoal`, но оставляет melee-атаку, target selector, LookControl, вертикальную физику и внешнее delta movement/knockback. Урон от источника, отличного от держателя, снимает hold синхронно; обычный урон и knockback продолжаются.
- `ExtractionManager.java` сохраняет mob-session между успешными взаимодействиями, чтобы держать моба до завершения, явной отмены, внешнего урона, смерти/выгрузки, disconnect, смены предмета, выхода за `extractMaxRange` или `mobHoldTimeoutTicks` (по умолчанию 100). Собственность — одна запись на UUID моба с UUID игрока, ID встроенного предмета, начальным и последним успешным тиком; обновление идёт на главном серверном потоке до следующего конкурирующего взаимодействия.
- `ExtractionStepBack.java` использует короткую серверную горизонтальную velocity, collision AABB, проверку полного хитбокса, повреждающих блоков/жидкостей, опоры под каждой занятой колонкой в пределах двух блоков и world minY. Скорость ограничивается остатком дистанции; ход не является мгновенным телепортом, motion посылается обычным velocity packet и помечается dirty. Значения: 1.5/2.5/4.0 блоков, cooldown 10 тиков.
- `PhysicsSync.java` увеличивает протокол канала с 2 до 3 и добавляет один held-флаг к extraction packet; `PhysicsClient.java` хранит состояние для наблюдателей, отправляет редкие облачные частицы и очищает состояние при release. `ServerEvents.java`, `ModConfig.java`, `buriedbrood.mixins.json`, en/ru lang, README и тесты дополнены. Старые hand/finger/grip файлы не менялись.
- Добавлены JUnit policy/geometry tests `src/test/java/dev/buriedbrood/MobHoldStepBackTest.java` и GameTest-сценарии в `BuriedBroodGameTests.java` для первого успешного шага, одного держателя, cancel/retry, timeout, completion, внешнего damage, death, disconnect path и безопасности стены/опасных блоков/ledge. В этой задаче тесты не запускаются.
- Ручное отпускание клавиши ПКМ по сущности vanilla-событием не передаётся серверу отдельным сообщением. Перерыв без новых успешных взаимодействий закрывается конфигурируемым timeout; смена предмета, диапазон, damage, смерть, disconnect и явный cancel обрабатываются сразу.

## Коррекция крепления рук

- Убрано уменьшение масштаба всей руки в зависимости от дистанции до цели: рукав/рука теперь остаются в масштабе торса первого лица (`0.64`), чтобы не отрываться от плеча.
- Удлинение предплечья ограничено 4% и больше не сжимает руку при слишком близкой цели. Если цель дальше естественного размаха, рука направлена к ней, но не вытягивается как резина.
- Добавлен JUnit-тест на ограничение растяжения. Эти изменения пока не собраны и не проверены в клиенте; имеющийся JAR остаётся старым.
