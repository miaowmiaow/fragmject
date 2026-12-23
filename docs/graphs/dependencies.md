# 模块依赖图

> 本文件由 `./gradlew graphUpdate` 生成，**请勿手工编辑**；CI 会校验其与模块依赖是否一致。
> 数据来源：各模块直接声明的 `ProjectDependency`，已排除测试配置与 `:benchmark`。

<!--region graph-->
```mermaid
%% 由 ./gradlew graphDump / graphUpdate 自动生成，请勿手工编辑
%% 边 = 各模块直接声明的 ProjectDependency（排除测试配置与 :benchmark）
graph TB
  subgraph g_app["app"]
    n_app[":app"]
  end
  subgraph g_core["core"]
    n_core_android_platform[":core:android-platform"]
    n_core_data_contract[":core:data-contract"]
    n_core_data_repository[":core:data-repository"]
    n_core_database[":core:database"]
    n_core_designsystem[":core:designsystem"]
    n_core_diagnostics[":core:diagnostics"]
    n_core_domain[":core:domain"]
    n_core_image_editor[":core:image-editor"]
    n_core_model[":core:model"]
    n_core_navigation_contract[":core:navigation-contract"]
    n_core_navigation_runtime[":core:navigation-runtime"]
    n_core_network[":core:network"]
    n_core_testing[":core:testing"]
    n_core_ui[":core:ui"]
    n_core_webview[":core:webview"]
  end
  subgraph g_feature_api["feature api"]
    n_feature_article_api[":feature:article:api"]
    n_feature_auth_api[":feature:auth:api"]
    n_feature_calendar_api[":feature:calendar:api"]
    n_feature_collection_api[":feature:collection:api"]
    n_feature_demo_api[":feature:demo:api"]
    n_feature_diagnostics_api[":feature:diagnostics:api"]
    n_feature_home_api[":feature:home:api"]
    n_feature_otp_api[":feature:otp:api"]
    n_feature_picture_api[":feature:picture:api"]
    n_feature_search_api[":feature:search:api"]
    n_feature_user_api[":feature:user:api"]
  end
  subgraph g_feature_impl["feature impl"]
    n_feature_article_impl[":feature:article:impl"]
    n_feature_auth_impl[":feature:auth:impl"]
    n_feature_calendar_impl[":feature:calendar:impl"]
    n_feature_collection_impl[":feature:collection:impl"]
    n_feature_demo_impl[":feature:demo:impl"]
    n_feature_diagnostics_impl[":feature:diagnostics:impl"]
    n_feature_home_impl[":feature:home:impl"]
    n_feature_otp_impl[":feature:otp:impl"]
    n_feature_picture_impl[":feature:picture:impl"]
    n_feature_search_impl[":feature:search:impl"]
    n_feature_user_impl[":feature:user:impl"]
  end
  subgraph g_other["other"]
    n_security[":security"]
    n_shell[":shell"]
  end
  n_app --> n_core_data_repository
  n_app --> n_core_database
  n_app --> n_core_designsystem
  n_app --> n_core_diagnostics
  n_app --> n_core_domain
  n_app --> n_core_navigation_contract
  n_app --> n_core_navigation_runtime
  n_app --> n_core_network
  n_app --> n_core_webview
  n_app --> n_feature_article_api
  n_app --> n_feature_article_impl
  n_app --> n_feature_auth_api
  n_app --> n_feature_auth_impl
  n_app --> n_feature_calendar_api
  n_app --> n_feature_calendar_impl
  n_app --> n_feature_collection_api
  n_app --> n_feature_collection_impl
  n_app --> n_feature_demo_api
  n_app --> n_feature_demo_impl
  n_app --> n_feature_diagnostics_api
  n_app --> n_feature_diagnostics_impl
  n_app --> n_feature_home_api
  n_app --> n_feature_home_impl
  n_app --> n_feature_otp_api
  n_app --> n_feature_otp_impl
  n_app --> n_feature_picture_api
  n_app --> n_feature_picture_impl
  n_app --> n_feature_search_api
  n_app --> n_feature_search_impl
  n_app --> n_feature_user_api
  n_app --> n_feature_user_impl
  n_app --> n_security
  n_core_data_contract --> n_core_model
  n_core_data_repository --> n_core_android_platform
  n_core_data_repository --> n_core_data_contract
  n_core_data_repository --> n_core_diagnostics
  n_core_data_repository --> n_core_domain
  n_core_data_repository --> n_core_model
  n_core_database --> n_core_android_platform
  n_core_database --> n_core_data_contract
  n_core_database --> n_core_domain
  n_core_database --> n_core_model
  n_core_domain --> n_core_model
  n_core_image_editor --> n_core_android_platform
  n_core_image_editor --> n_core_domain
  n_core_network --> n_core_android_platform
  n_core_network --> n_core_data_contract
  n_core_network --> n_core_domain
  n_core_network --> n_core_model
  n_core_testing --> n_core_domain
  n_core_ui --> n_core_designsystem
  n_core_ui --> n_core_domain
  n_core_ui --> n_core_model
  n_core_webview --> n_core_android_platform
  n_core_webview --> n_core_domain
  n_feature_article_api --> n_core_navigation_contract
  n_feature_article_impl --> n_core_designsystem
  n_feature_article_impl --> n_core_domain
  n_feature_article_impl --> n_core_model
  n_feature_article_impl --> n_core_navigation_contract
  n_feature_article_impl --> n_core_navigation_runtime
  n_feature_article_impl --> n_core_ui
  n_feature_article_impl --> n_core_webview
  n_feature_article_impl --> n_feature_article_api
  n_feature_auth_api --> n_core_navigation_contract
  n_feature_auth_impl --> n_core_designsystem
  n_feature_auth_impl --> n_core_domain
  n_feature_auth_impl --> n_core_navigation_contract
  n_feature_auth_impl --> n_core_navigation_runtime
  n_feature_auth_impl --> n_core_ui
  n_feature_auth_impl --> n_feature_auth_api
  n_feature_calendar_api --> n_core_navigation_contract
  n_feature_calendar_impl --> n_core_designsystem
  n_feature_calendar_impl --> n_core_domain
  n_feature_calendar_impl --> n_core_navigation_contract
  n_feature_calendar_impl --> n_core_navigation_runtime
  n_feature_calendar_impl --> n_core_ui
  n_feature_calendar_impl --> n_feature_calendar_api
  n_feature_collection_api --> n_core_navigation_contract
  n_feature_collection_impl --> n_core_designsystem
  n_feature_collection_impl --> n_core_domain
  n_feature_collection_impl --> n_core_model
  n_feature_collection_impl --> n_core_navigation_contract
  n_feature_collection_impl --> n_core_navigation_runtime
  n_feature_collection_impl --> n_core_ui
  n_feature_collection_impl --> n_feature_collection_api
  n_feature_demo_api --> n_core_navigation_contract
  n_feature_demo_impl --> n_core_designsystem
  n_feature_demo_impl --> n_core_navigation_contract
  n_feature_demo_impl --> n_core_navigation_runtime
  n_feature_demo_impl --> n_core_ui
  n_feature_demo_impl --> n_core_webview
  n_feature_demo_impl --> n_feature_demo_api
  n_feature_diagnostics_api --> n_core_navigation_contract
  n_feature_diagnostics_impl --> n_core_designsystem
  n_feature_diagnostics_impl --> n_core_domain
  n_feature_diagnostics_impl --> n_core_navigation_contract
  n_feature_diagnostics_impl --> n_core_navigation_runtime
  n_feature_diagnostics_impl --> n_core_ui
  n_feature_diagnostics_impl --> n_feature_diagnostics_api
  n_feature_home_api --> n_core_navigation_contract
  n_feature_home_impl --> n_core_designsystem
  n_feature_home_impl --> n_core_domain
  n_feature_home_impl --> n_core_model
  n_feature_home_impl --> n_core_navigation_contract
  n_feature_home_impl --> n_core_navigation_runtime
  n_feature_home_impl --> n_core_ui
  n_feature_home_impl --> n_feature_home_api
  n_feature_otp_api --> n_core_navigation_contract
  n_feature_otp_impl --> n_core_designsystem
  n_feature_otp_impl --> n_core_domain
  n_feature_otp_impl --> n_core_navigation_contract
  n_feature_otp_impl --> n_core_navigation_runtime
  n_feature_otp_impl --> n_core_ui
  n_feature_otp_impl --> n_core_webview
  n_feature_otp_impl --> n_feature_otp_api
  n_feature_picture_api --> n_core_navigation_contract
  n_feature_picture_impl --> n_core_designsystem
  n_feature_picture_impl --> n_core_domain
  n_feature_picture_impl --> n_core_image_editor
  n_feature_picture_impl --> n_core_navigation_contract
  n_feature_picture_impl --> n_core_navigation_runtime
  n_feature_picture_impl --> n_core_ui
  n_feature_picture_impl --> n_feature_picture_api
  n_feature_search_api --> n_core_navigation_contract
  n_feature_search_impl --> n_core_designsystem
  n_feature_search_impl --> n_core_domain
  n_feature_search_impl --> n_core_model
  n_feature_search_impl --> n_core_navigation_contract
  n_feature_search_impl --> n_core_navigation_runtime
  n_feature_search_impl --> n_core_ui
  n_feature_search_impl --> n_feature_search_api
  n_feature_user_api --> n_core_navigation_contract
  n_feature_user_impl --> n_core_designsystem
  n_feature_user_impl --> n_core_domain
  n_feature_user_impl --> n_core_model
  n_feature_user_impl --> n_core_navigation_contract
  n_feature_user_impl --> n_core_navigation_runtime
  n_feature_user_impl --> n_core_ui
  n_feature_user_impl --> n_core_webview
  n_feature_user_impl --> n_feature_user_api
```
<!--endregion graph-->
