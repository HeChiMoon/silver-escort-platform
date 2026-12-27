<script setup lang="ts">
import { onLaunch } from '@dcloudio/uni-app'
import { pinia, useSession } from './stores/session'

onLaunch(() => useSession(pinia).restore())
</script>

<style src="./theme.css"></style>
